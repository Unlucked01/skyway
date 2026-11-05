# SkyWay proxy

From repository root, Python 3.12+:

```sh
uv venv --python 3.13 backend/.venv
uv pip install --python backend/.venv/bin/python -e './backend[dev]'
backend/.venv/bin/python -m pytest backend/tests -q
backend/.venv/bin/python -m uvicorn skyway.app:app --host 127.0.0.1 --port 8000
```

Set SERPAPI_API_KEY in the server environment. The example file is documentation, not auto-loaded. Missing key returns UPSTREAM_AUTH without contacting the provider. To probe explicitly: `backend/.venv/bin/python backend/scripts/probe_provider.py CDG FRA YYYY-MM-DD` (future date). Never commit output containing credentials.

One worker. Keep SKYWAY_QUOTA_PATH on persistent writable storage. Every attempted upstream call consumes a conservative local reservation; restarts do not reset it. Defaults cap 50/hour, 250/calendar month UTC. `force=true` bypasses provider cache, subject to a 15-second per-query cooldown. No orders/payment routes.

Development uses loopback, reachable from Android emulator via 10.0.2.2. Public hosting is not configured: before exposing this service, terminate TLS at a reverse proxy, configure a source IP allowlist for the lab and connection rate limits there, and keep uvicorn private. Do not trust arbitrary forwarded IP headers. Production Android requires HTTPS.
