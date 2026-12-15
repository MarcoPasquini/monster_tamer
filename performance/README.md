# Gateway performance tests

Locust exercises the public HTTPS gateway with real Keycloak JWTs. It validates response bodies, records latency/failures, and never calls backend containers directly.

## Setup

Start the complete stack and sign in with an initialized test account that has a valid active team. Create a virtual environment and install the pinned dependency:

```bash
python3 -m venv performance/.venv
performance/.venv/bin/pip install -r performance/requirements.txt
```

Provide either an access token or a refresh token from that account. The refresh-token option is recommended for runs longer than the access-token lifetime:

```bash
export LOCUST_REFRESH_TOKEN='...'
```

For a short run, `LOCUST_ACCESS_TOKEN` is sufficient. Alternatively, store a token in an ignored local file and set `LOCUST_ACCESS_TOKEN_FILE` or `LOCUST_REFRESH_TOKEN_FILE`; this avoids putting it in shell history. Tokens are held in memory and are not included in Locust request names or reports. `LOCUST_CLIENT_ID` defaults to `monster-tamer-web`.

`LOCUST_CA_CERT` defaults to `.local/secrets/traefik-tls-cert.pem`. Set it to the gateway CA certificate when using a different deployment. Do not disable TLS verification.

## Run

Interactive UI at <http://localhost:8089>:

```bash
performance/.venv/bin/locust -f performance/locustfile.py \
  --host https://localhost:8443
```

Headless three-user run with CSV and HTML reports:

```bash
mkdir -p performance/results
performance/.venv/bin/locust -f performance/locustfile.py \
  --host https://localhost:8443 --headless \
  --users 3 --spawn-rate 1 --run-time 2m \
  --csv performance/results/gateway \
  --html performance/results/gateway.html
```

The default workload covers aggregated bootstrap and preparation screens, encounter history and details, daily-bonus state, and rejection of unauthenticated gateway requests. Start with a small user count: the local Traefik configuration limits API traffic per source IP, so `429` responses under higher loads are expected backpressure and remain visible as failures.

## Complete encounter journey

Run one stateful journey with a dedicated disposable account:

```bash
performance/.venv/bin/locust -f performance/locustfile.py CoreEncounterUser \
  --host https://localhost:8443 --headless --users 1 --spawn-rate 1 \
  --csv performance/results/encounter \
  --html performance/results/encounter.html
```

This journey creates a locked preview, starts an encounter with idempotency keys, performs a flight action, checks its persisted action log, and polls settlement and history until the final result is available. Flight applies the normal HP/knockdown penalty. Use a separate account for repeated journeys; `LOCUST_CORE_ACCESS_TOKEN(_FILE)` and `LOCUST_CORE_REFRESH_TOKEN(_FILE)` override the default credentials for this workload. The class also runs once alongside the default workload when enough users are spawned.

For another Keycloak realm or public client, update `TOKEN_PATH` or set the corresponding `LOCUST_CLIENT_ID`/`LOCUST_CORE_CLIENT_ID`. Reports are written only when the CSV/HTML options are supplied, and `performance/results` is ignored by Git.
