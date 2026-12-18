# Matrix TURN Manager

A small server-side Metered credential broker for Matrix. Metered Secret Keys remain in Railway variables and are never sent to Android clients.

## Railway variables

Set these on the service (never in Git):

- `TURN_CLIENT_TOKEN`: random long value embedded in the Matrix client build.
- `TURN_ADMIN_TOKEN`: separate random admin secret.
- `METERED_A_DOMAIN`: account A app domain, e.g. `cammonitorxman.metered.live`.
- `METERED_A_SECRET_KEY`: account A Secret Key.
- `METERED_B_DOMAIN` and `METERED_B_SECRET_KEY`: optional second Metered account.
- `METERED_C_DOMAIN` and `METERED_C_SECRET_KEY`: optional third Metered account.
- `CLOUDFLARE_TURN_KEY_ID` and `CLOUDFLARE_TURN_KEY_SECRET`: optional Cloudflare Realtime TURN key ID and secret. Keep both only in Railway; never put them in the APK or Git.
- `TURN_FAILOVER_THRESHOLD`: usage ratio for automatic failover; default `0.90`.
- `TURN_CREDENTIAL_TTL_SECONDS`: default `172800` (48 hours).
- `TURN_ROTATE_MS`: default `86400000` (24 hours).

## Routes

- `GET /health` public health check.
- `GET /v1/ice` requires `Authorization: Bearer TURN_CLIENT_TOKEN`; returns a complete ICE server array and selected provider/account. It prefers eligible Metered accounts and falls back to Cloudflare Realtime TURN when no Metered account is eligible or the selected/fallback Metered credentials fail.
- `GET /admin/status` requires `TURN_ADMIN_TOKEN`; shows quota/usage and credential readiness without exposing secrets.
- `POST /admin/active-account` requires `TURN_ADMIN_TOKEN`; JSON body: `{"account":"AUTO"}`, `{"account":"A"}`, or `{"account":"B"}`, or `{"account":"C"}`.

Automatic mode selects an eligible Metered account below the configured quota threshold, preferring the lowest usage ratio across configured A/B/C accounts. If no Metered account is eligible or Metered credential/ICE retrieval fails, it generates short-lived Cloudflare TURN credentials using the Cloudflare key ID and secret. Cloudflare credentials are generated server-side per request and never expose the TURN key to Android. Cloudflare credential TTL is capped at 48 hours. If no provider is configured or available, the endpoint returns STUN-only fallback.

## Security notes

The client token is a usage gate, not a secret once shipped in an APK. TURN passwords are short-lived credentials and are necessarily delivered to the app. Protect admin routes with a separate high-entropy token. Never log request headers, query strings, Metered keys, or TURN passwords.
