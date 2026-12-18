import http from "node:http";
import { URL } from "node:url";
import crypto from "node:crypto";

const PORT = Number(process.env.PORT || 3000);
const CLIENT_TOKEN = process.env.TURN_CLIENT_TOKEN || "matrix-android-v1";
const ADMIN_TOKEN = process.env.TURN_ADMIN_TOKEN || "";
const THRESHOLD = Math.min(0.99, Math.max(0.5, Number(process.env.TURN_FAILOVER_THRESHOLD || 0.90)));
const CREDENTIAL_TTL = Math.max(6 * 60 * 60, Number(process.env.TURN_CREDENTIAL_TTL_SECONDS || 172800));
const ROTATE_MS = Math.max(60 * 60 * 1000, Number(process.env.TURN_ROTATE_MS || 86400000));
const RATE_LIMIT = Number(process.env.TURN_RATE_LIMIT_PER_MINUTE || 60);
const STUN = [{ urls: "stun:stun.l.google.com:19302" }, { urls: "stun:stun1.l.google.com:19302" }];

const accounts = ["A", "B", "C"].map((id) => ({
  id,
  domain: process.env[`METERED_${id}_DOMAIN` || ""],
  secretKey: process.env[`METERED_${id}_SECRET_KEY` || ""],
  credential: null,
  pendingCredential: null,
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
  account.pendingCredential = { apiKey: data.apiKey, username: data.username, createdAt: Date.now(), readyAt: Date.now() + 120000 };
  account.lastError = null;
}
async function ensureCredential(account, force = false) {
  if (account.pendingCredential) return;
  if (!force && account.credential && Date.now() < account.credential.createdAt + CREDENTIAL_TTL * 1000 - 6 * 60 * 60 * 1000) return;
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
  if (account.pendingCredential && Date.now() >= account.pendingCredential.readyAt) {
    account.credential = account.pendingCredential;
    account.pendingCredential = null;
  }
  if (!account.credential) return null;
  const url = new URL(`https://${account.domain}/api/v1/turn/credentials`);
  url.searchParams.set("apiKey", account.credential.apiKey);
  const response = await fetch(url, { signal: AbortSignal.timeout(12000) });
  if (!response.ok) throw new Error(`Metered ICE fetch failed: ${response.status}`);
  const servers = await response.json();
  if (!Array.isArray(servers) || !servers.some((s) => String(s.urls || "").startsWith("turn"))) throw new Error("Metered returned no TURN URLs");
  return servers;
}
async function createCloudflareIceServers() {
  const keyId = process.env.CLOUDFLARE_TURN_KEY_ID || "";
  const keySecret = process.env.CLOUDFLARE_TURN_KEY_SECRET || "";
  if (!keyId || !keySecret) return null;
  const response = await fetch(
    `https://rtc.live.cloudflare.com/v1/turn/keys/${encodeURIComponent(keyId)}/credentials/generate-ice-servers`,
    {
      method: "POST",
      headers: {
        authorization: `Bearer ${keySecret}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({ ttl: Math.min(172800, CREDENTIAL_TTL) }),
      signal: AbortSignal.timeout(12000),
    },
  );
  if (!response.ok) throw new Error(`Cloudflare TURN credential API ${response.status}`);
  const data = await response.json();
  if (!Array.isArray(data.iceServers) || !data.iceServers.some((s) => (Array.isArray(s.urls) ? s.urls : [s.urls]).some((u) => String(u || "").startsWith("turn")))) {
    throw new Error("Cloudflare returned no TURN URLs");
  }
  return data.iceServers;
}
async function cloudflareFallback(reason) {
  try {
    const iceServers = await createCloudflareIceServers();
    if (!iceServers) return null;
    return { version: 1, account: "CLOUDFLARE", provider: "cloudflare", failover: true, fallbackReason: reason, iceServers };
  } catch (error) {
    return { error: error.message };
  }
}
async function chooseAccount() {
  await Promise.all(accounts.map(refreshUsage));
  if (manualAccount !== "AUTO") return accounts.find((a) => a.id === manualAccount) || null;
  const healthy = accounts.filter((a) => !a.usage || a.usage.ratio < THRESHOLD);
  healthy.sort((a, b) => (a.usage?.ratio ?? 0) - (b.usage?.ratio ?? 0));
  if (healthy.length) return healthy[0];
  return null;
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
      if (!account) {
        const cloud = await cloudflareFallback("no_eligible_metered_account");
        if (cloud && !cloud.error) return json(res, 200, cloud);
        return json(res, 503, { error: "no_turn_provider_available", detail: cloud?.error || "Cloudflare TURN is not configured", iceServers: STUN });
      }
      try {
        await ensureCredential(account);
        const iceServers = await getIceServers(account);
        return json(res, 200, { version: 1, account: account.id, expiresAt: new Date(account.credential.createdAt + CREDENTIAL_TTL * 1000).toISOString(), iceServers });
      } catch (error) {
        account.lastError = error.message;
        const fallback = accounts
          .filter((a) => a.id !== account.id && (!a.usage || a.usage.ratio < THRESHOLD))
          .sort((a, b) => (a.usage?.ratio ?? 0) - (b.usage?.ratio ?? 0))[0] || null;
        if (fallback) {
          try {
            await ensureCredential(fallback);
            const iceServers = await getIceServers(fallback);
            return json(res, 200, { version: 1, account: fallback.id, provider: "metered", expiresAt: new Date(fallback.credential.createdAt + CREDENTIAL_TTL * 1000).toISOString(), iceServers, failover: true });
          } catch (fallbackError) { fallback.lastError = fallbackError.message; }
        }
        const cloud = await cloudflareFallback(`metered_${account.id}_failed`);
        if (cloud && !cloud.error) return json(res, 200, cloud);
        return json(res, 503, { error: "turn_unavailable", detail: cloud?.error || "Cloudflare TURN is not configured", iceServers: STUN });
      }
    }
    if (url.pathname.startsWith("/admin/")) {
      if (!authorized(req, ADMIN_TOKEN)) return json(res, 401, { error: "unauthorized" });
      if (req.method === "GET" && url.pathname === "/admin/status") {
        await Promise.all(accounts.map(refreshUsage));
        return json(res, 200, { mode: manualAccount, threshold: THRESHOLD, cloudflareConfigured: !!(process.env.CLOUDFLARE_TURN_KEY_ID && process.env.CLOUDFLARE_TURN_KEY_SECRET), accounts: accounts.map((a) => ({ id: a.id, configured: true, usage: a.usage, credentialReady: !!a.credential && Date.now() >= a.credential.readyAt, lastError: a.lastError })) });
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
