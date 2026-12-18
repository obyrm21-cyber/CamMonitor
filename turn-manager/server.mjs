import http from "node:http";
import { URL } from "node:url";
import crypto from "node:crypto";

const PORT = Number(process.env.PORT || 3000);
const CLIENT_TOKEN = process.env.TURN_CLIENT_TOKEN || "";
const ADMIN_TOKEN = process.env.TURN_ADMIN_TOKEN || "";
const THRESHOLD = Math.min(0.99, Math.max(0.5, Number(process.env.TURN_FAILOVER_THRESHOLD || 0.90)));
const CREDENTIAL_TTL = Math.max(6 * 60 * 60, Number(process.env.TURN_CREDENTIAL_TTL_SECONDS || 172800));
const ROTATE_MS = Math.max(60 * 60 * 1000, Number(process.env.TURN_ROTATE_MS || 86400000));
const RATE_LIMIT = Number(process.env.TURN_RATE_LIMIT_PER_MINUTE || 60);
const STUN = [{ urls: "stun:stun.l.google.com:19302" }, { urls: "stun:stun1.l.google.com:19302" }];

const accounts = ["A", "B"].map((id) => ({
  id,
  domain: process.env[`METERED_${id}_DOMAIN` || ""],
  secretKey: process.env[`METERED_${id}_SECRET_KEY` || ""],
  credential: null,
  usage: null,
  lastError: null,
})).filter((a) => a.domain && a.secretKey);

let manualAccount = process.env.TURN_ACTIVE_ACCOUNT?.toUpperCase() || "AUTO";
const requests = new Map();

function json(res, status, body) {
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
  });
  res.end(JSON.stringify(body));
}
function authorized(req, token) {
  if (!token) return false;
  const value = req.headers.authorization || "";
  const supplied = value.startsWith("Bearer ") ? value.slice(7) : "";
  if (supplied.length !== token.length) return false;
  return crypto.timingSafeEqual(Buffer.from(supplied), Buffer.from(token));
}
function rateAllowed(req) {
  const ip = req.socket.remoteAddress || "unknown";
  const now = Date.now();
  const entry = requests.get(ip) || { start: now, count: 0 };
  if (now - entry.start >= 60000) { entry.start = now; entry.count = 0; }
  entry.count += 1;
  requests.set(ip, entry);
  return entry.count <= RATE_LIMIT;
}
async function meterRequest(account, path, init = {}) {
  const url = new URL(`https://${account.domain}/api/${path}`);
  if (path.includes("secretKey=")) throw new Error("Secret key must not be embedded in a path argument");
  url.searchParams.set("secretKey", account.secretKey);
  const response = await fetch(url, { ...init, signal: AbortSignal.timeout(12000) });
  if (!response.ok) throw new Error(`Metered API ${response.status}`);
  return response.json();
}
async function createCredential(account) {
  const url = new URL(`https://${account.domain}/api/v1/turn/credential`);
  url.searchParams.set("secretKey", account.secretKey);
  const response = await fetch(url, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ expiryInSeconds: CREDENTIAL_TTL, label: "matrix-runtime-pool" }),
    signal: AbortSignal.timeout(12000),
  });
  if (!response.ok) throw new Error(`Metered credential create failed: ${response.status}`);
  const data = await response.json();
  if (!data.apiKey) throw new Error("Metered credential response omitted apiKey");
  account.credential = { apiKey: data.apiKey, username: data.username, createdAt: Date.now(), readyAt: Date.now() + 120000 };
  account.lastError = null;
}
async function findExistingCredential(account) {
  try {
    const url = new URL(`https://${account.domain}/api/v2/turn/credentials`);
    url.searchParams.set("secretKey", account.secretKey);
    url.searchParams.set("label", "matrix-runtime-pool");
    const response = await fetch(url, { signal: AbortSignal.timeout(12000) });
    if (!response.ok) return false;
    const payload = await response.json();
    const found = (payload.data || []).find((item) => !item.expired && item.apiKey);
    if (!found) return false;
    account.credential = { apiKey: found.apiKey, username: found.username, createdAt: Date.now(), readyAt: 0 };
    return true;
  } catch { return false; }
}
async function ensureCredential(account, force = false) {
  if (!force && account.credential && Date.now() < account.credential.createdAt + CREDENTIAL_TTL * 1000 - 6 * 60 * 60 * 1000) return;
  if (!force && await findExistingCredential(account)) return;
  await createCredential(account);
}
async function refreshUsage(account) {
  try {
    const url = new URL(`https://${account.domain}/api/v1/turn/current_usage`);
    url.searchParams.set("secretKey", account.secretKey);
    const response = await fetch(url, { signal: AbortSignal.timeout(10000) });
    if (!response.ok) throw new Error(`Metered usage API ${response.status}`);
    const data = await response.json();
    const quota = Number(data.quotaInGB);
    const usage = Number(data.usageInGB);
    account.usage = { quotaInGB: quota, usageInGB: usage, overageInGB: Number(data.overageInGB || 0), ratio: quota > 0 ? usage / quota : 1, checkedAt: new Date().toISOString() };
    account.lastError = null;
  } catch (error) {
    account.lastError = error.message;
  }
}
async function getIceServers(account) {
  if (!account.credential || Date.now() < account.credential.readyAt) return null;
  const url = new URL(`https://${account.domain}/api/v1/turn/credentials`);
  url.searchParams.set("apiKey", account.credential.apiKey);
  const response = await fetch(url, { signal: AbortSignal.timeout(12000) });
  if (!response.ok) throw new Error(`Metered ICE fetch failed: ${response.status}`);
  const servers = await response.json();
  if (!Array.isArray(servers) || !servers.some((s) => String(s.urls || "").startsWith("turn"))) throw new Error("Metered returned no TURN URLs");
  return servers;
}
async function chooseAccount() {
  await Promise.all(accounts.map(refreshUsage));
  if (manualAccount !== "AUTO") return accounts.find((a) => a.id === manualAccount) || null;
  const healthy = accounts.filter((a) => a.usage && a.usage.ratio < THRESHOLD);
  healthy.sort((a, b) => a.usage.ratio - b.usage.ratio);
  if (healthy.length) return healthy[0];
  const withUsage = accounts.filter((a) => a.usage).sort((a, b) => a.usage.ratio - b.usage.ratio);
  return withUsage[0] || accounts[0] || null;
}
async function readBody(req) {
  let raw = "";
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 4096) throw new Error("Request body too large");
  }
  return raw ? JSON.parse(raw) : {};
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  try {
    if (req.method === "GET" && url.pathname === "/health") return json(res, 200, { ok: true, service: "matrix-turn-manager" });
    if (req.method === "GET" && url.pathname === "/v1/ice") {
      if (!authorized(req, CLIENT_TOKEN)) return json(res, 401, { error: "unauthorized" });
      if (!rateAllowed(req)) return json(res, 429, { error: "rate_limited" });
      const account = await chooseAccount();
      if (!account) return json(res, 503, { error: "no_metered_account_configured", iceServers: STUN });
      try {
        await ensureCredential(account);
        const iceServers = await getIceServers(account);
        return json(res, 200, { version: 1, account: account.id, expiresAt: new Date(account.credential.createdAt + CREDENTIAL_TTL * 1000).toISOString(), iceServers });
      } catch (error) {
        account.lastError = error.message;
        const fallback = accounts.find((a) => a.id !== account.id && a.usage && a.usage.ratio < THRESHOLD);
        if (fallback) {
          try {
            await ensureCredential(fallback);
            const iceServers = await getIceServers(fallback);
            return json(res, 200, { version: 1, account: fallback.id, expiresAt: new Date(fallback.credential.createdAt + CREDENTIAL_TTL * 1000).toISOString(), iceServers, failover: true });
          } catch (fallbackError) { fallback.lastError = fallbackError.message; }
        }
        return json(res, 503, { error: "turn_unavailable", iceServers: STUN });
      }
    }
    if (url.pathname.startsWith("/admin/")) {
      if (!authorized(req, ADMIN_TOKEN)) return json(res, 401, { error: "unauthorized" });
      if (req.method === "GET" && url.pathname === "/admin/status") {
        await Promise.all(accounts.map(refreshUsage));
        return json(res, 200, { mode: manualAccount, threshold: THRESHOLD, accounts: accounts.map((a) => ({ id: a.id, configured: true, usage: a.usage, credentialReady: !!a.credential && Date.now() >= a.credential.readyAt, lastError: a.lastError })) });
      }
      if (req.method === "POST" && url.pathname === "/admin/active-account") {
        const body = await readBody(req);
        const next = String(body.account || "").toUpperCase();
        if (!["AUTO", ...accounts.map((a) => a.id)].includes(next)) return json(res, 400, { error: "invalid_or_unconfigured_account" });
        manualAccount = next;
        return json(res, 200, { ok: true, mode: manualAccount });
      }
    }
    return json(res, 404, { error: "not_found" });
  } catch (error) {
    return json(res, 500, { error: "internal_error" });
  }
});

async function initialize() {
  for (const account of accounts) {
    try { await ensureCredential(account); }
    catch (error) { account.lastError = error.message; }
  }
}
await initialize();
setInterval(() => {
  for (const account of accounts) ensureCredential(account, true).catch((error) => { account.lastError = error.message; });
}, ROTATE_MS).unref();

server.listen(PORT, "0.0.0.0", () => process.stdout.write(`Matrix TURN manager listening on ${PORT}\n`));
