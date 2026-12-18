# Client Management Console (dsh-manager)

English · [简体中文](README.md)

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A separated front-end/back-end client state management system. During a session lifecycle, the desktop client reports login/heartbeat/close status; the web console provides real-time online monitoring, session details, version distribution statistics, exception tracking and model management.

- Backend: Spring Boot 3 (JDK 17) + MySQL (partitioned) + Redis (optional acceleration)
- Frontend: Vue 3 + TypeScript + Element Plus + Vite

Source code is maintained equally on GitHub and Gitee: [GitHub](https://github.com/sduwall/dsh-manager) · [Gitee](https://gitee.com/sduwall/dsh-manager). For external services (Centrifugo, Langfuse, MySQL, Redis), including download, offline deployment and license boundaries, see the [External Services guide](docs/EXTERNAL_SERVICES.md).

## Features

| Module | Capabilities |
| --- | --- |
| Status reporting | Unified LOGIN / HEARTBEAT / CLOSE interface |
| Data storage | Session summary table (upsert) + detail log table (monthly RANGE partitioning) |
| Server-side fallback | Heartbeat timeout marked TIMEOUT; detail partition pre-creation/cleanup (ShedLock single-instance lock) |
| Redis acceleration (optional) | Online-session cache and online ZSet; on failure it degrades to DB, which remains the single source of truth |
| Query APIs | Online list/overview, session details/report timeline, version distribution, exception sessions, model management |
| Web console | Real-time online monitoring, session details, version distribution, exception tracking, model management |

## Plugin / Skill Offline Notifications

When the console takes a plugin/skill catalog item offline (`PUT /api/v1/plugin/info` with `status=0`) or deletes it, the backend publishes an `OFFLINE` event to online desktop clients through the built-in [Centrifugo](https://github.com/centrifugal/centrifugo) channel. Clients immediately re-fetch `/api/v1/capability/catalog/list`. Offline clients are covered by a fallback of "fetch on startup + every 5 minutes".

- Deployment: configure `DSH_CENTRIFUGO_HMAC_SECRET` / `DSH_CENTRIFUGO_API_KEY` in the root `.env` (cold-start seeds only). `docker compose up -d` also starts `centrifugo:8000` (running with `--watch-config-file`). If credentials are missing, the backend no-ops automatically; catalog offline/online itself is unaffected, and clients degrade to periodic polling.
- Client credentials: `GET /api/v1/capability/push/token` (OIDC Bearer) returns a short-lived HS256 token and subscription channels. This path is already in the desktop app's `/api/v1/capability` allowlist, so no new Rust command is required.
- Event payload: `{eventType, capCode, capType, version, status, eventTime}`. It only carries change identifiers; the client fetches the full catalog itself.

### Secret Rotation (effective without restart)

The authoritative values are in the console "General → Real-time push" block. On startup they are filled from `.env` seeds; the API always returns masked values and never returns plaintext:

| Config item | Purpose | Rotation |
| --- | --- | --- |
| `centrifugoApiKey` | Server `POST /api/publish` `X-API-Key` | Effective immediately on change: the backend publishes with the new key and rewrites the config file; Centrifugo rebuilds in-process on file change and online connections reconnect briefly. |
| `centrifugoHmacSecret` | Signs client connection JWTs | On change, the old value is automatically written to `centrifugoHmacPreviousSecret` with a 24h overlap window; old tokens can still reconnect during the window and clients renew before expiry. |
| `centrifugoHmacPreviousSecret` / `centrifugoHmacPreviousValidUntil` | Old secret and expiry (Unix seconds) | Usually left empty for automatic management; fill manually only to shorten the overlap. |

Flow: console save → `tbl_dict` version +1 → effective on this node immediately, converged on other nodes via Redis broadcast / 15s polling → `CentrifugoConfigWriter` overwrites `dsh-manager-backend/runtime/centrifugo/config.json` (including the previous key) every 5s → Centrifugo picks up the change within 250ms and rebuilds **in the same process**, no `docker restart` needed. HMAC uses `hmac_previous_secret_key` so old tokens are not kicked during rotation. Setting the secret back to empty falls back to the `.env` seed.

> `config.json` contains plaintext secrets and is ignored by `.gitignore`. Compose mounts its directory; on first start, if the file does not exist, the `.env` seeds are used to generate the initial values. Secrets must be at least 16 characters; `openssl rand -hex 32` is recommended.

### Role Grants with Expiry (Temporary Authorization)

User-to-role grants can carry an expiry time, which is useful for contractors, temporary projects, or time-limited access:

- When editing a user, each functional role can have its own expiry time; **leave it empty for permanent access**. Once expired, the role is excluded when the IdP issues/refreshes tokens and when the backend recomputes permissions and menus. The grant row is kept (not deleted) and can be renewed at any time in the edit dialog (clearing the time restores permanent access).
- The role tags in the user list show the expiry date; expired roles are greyed out and marked "Expired". The "Grant status" filter defaults to "All grants". With no role selected, users are filtered by mutually exclusive aggregate states: "All active" / "Partially expired" / "All expired"; when a specific role is selected, the filter switches to that role's "Active" / "Expired" state (menu roles are included). Bulk granting supports a shared expiry time, but it **only applies to newly granted roles**. Roles the user already holds keep their original expiry and are neither overwritten nor auto-renewed.
- Propagation delay: an already-issued access token still carries the old permissions until it expires (up to 1 hour by default, adjustable below); the menu cache is recomputed within at most 60 seconds. To revoke access immediately, shorten the access-token TTL or ask the user to re-login / refresh the token.
- The "last enabled administrator" guard also applies to expiry: the only enabled administrator cannot have the ADMIN role removed or set to expire, so the system can never be left without an administrator.
- Only user-to-role grants support expiry at this time; account validity and role-permission / menu-template validity are not supported yet.

Database upgrade: Flyway `V56__user_role_expire_and_oidc_ttl.sql` adds an `expire_time` column and index to `tbl_oidc_user_role` and seeds the five token-TTL settings. For environments not using Flyway, run the idempotent manual script
`dsh-manager-backend/external_docs/sql/20261214/user_role_expire_and_oidc_ttl.sql` (works on MySQL 5.7 / 8.0).
**Upgrade order**: let the backend run the Flyway migration first (or execute the manual script), then start the new IdP. The IdP shares the same database as the backend; if the `expire_time` column is missing, the IdP role queries will fail.

### OIDC Token and Session Lifetimes (Effective Without Restart)

The lifetimes of access tokens, ID tokens, refresh tokens, authorization codes, and SSO sessions can be changed in the console under **General → Auth & Security** without restarting the IdP:

| Setting | Meaning | Default | Allowed range (seconds) |
| --- | --- | --- | --- |
| `oidcAccessTokenTtl` | access_token lifetime | 3600 (1 hour) | 60–86400 |
| `oidcIdTokenTtl` | id_token lifetime | 3600 (1 hour) | 60–86400 |
| `oidcRefreshTokenTtl` | refresh_token lifetime | 2592000 (30 days) | 3600–31536000 |
| `oidcCodeTtl` | authorization code lifetime (single use) | 300 (5 minutes) | 30–3600 |
| `oidcSessionTtl` | browser SSO session lifetime | 43200 (12 hours) | 300–604800 |

Precedence: the `tbl_dict` value wins over the IdP `application.yml` defaults (`dsh.oidc.*-ttl`). A missing, non-integer, or out-of-range value falls back to the default and logs a warning; login is never blocked. The IdP polls every 10 seconds by default (`DSH_OIDC_TTL_REFRESH_MS` to adjust); with Redis subscription enabled (`DSH_OIDC_REDIS_ENABLED=true`, reusing `DSH_REDIS_HOST` / `DSH_REDIS_PORT`), saving in the console publishes on the `dsh:general-setting:refresh` channel for near-real-time reload.

> Lifetime changes only affect **newly issued** tokens and sessions. The expiry of already-issued tokens and the stored expiry of refresh tokens / sessions are not retroactively changed. Shortening the access-token TTL makes permission changes take effect faster, at the cost of more frequent refreshes.

## Submodules

| Submodule | Description | Docs |
| --- | --- | --- |
| [`dsh-manager-backend`](dsh-manager-backend/) | Spring Boot backend: reporting APIs, query/statistics APIs, scheduled jobs | [Backend README](dsh-manager-backend/README.md), [`external_docs/`](dsh-manager-backend/external_docs/) |
| [`dsh-manager-frontend`](dsh-manager-frontend/) | Vue 3 console web app | [Frontend README](dsh-manager-frontend/README.md), [`requirements/`](dsh-manager-frontend/requirements/) |

> Client integration guides, API contracts, configuration, deployment and test commands are in each submodule's README and docs directory (backend: `external_docs/`; frontend: `requirements/`). Each submodule can be delivered independently.

## Local Dependencies

See [`docker-compose.yml`](docker-compose.yml), which provides MySQL 5.7.28 + Redis 7 (local default database `testdb`). **Before starting the databases you must inject the two credential variables below**; Compose enforces this with `${VAR:?}` and aborts with an error instead of starting with an empty password:

```bash
docker compose up -d
```

Then initialize the database and start the backend per the [backend README](dsh-manager-backend/README.md), start the console per the [frontend README](dsh-manager-frontend/README.md), and start [`dsh-oidc-sso`](dsh-oidc-sso/) for single sign-on.

> Integration tests (`mvn -Pit test`) use a separate database `testdb_it` and never touch the development database `testdb` — avoiding test scripts rebuilding tables and wiping real local data. See the backend README for database creation.

## Local Configuration & Credentials (read before changing environments)

**The repository contains zero plaintext credentials**: passwords in `application-local.yml`, `application-it.yml`, `application-verify.yml`, `docker-compose.yml` and all documentation are environment-variable placeholders. Configuration itself (datasource addresses, Redis, reporting parameters, OIDC, rate limiting, tracking, etc.) is committed, so a clone does not lose it; credentials go in a local `.env` (not committed) or system environment variables and must be set once per environment.

**Option 1 (recommended): root `.env`** — ignored by `.gitignore`. After cloning, do this once:

```bash
cp .env.example .env
# Edit .env and fill in the values for this machine (KEY=VALUE, no quotes, no spaces)
```

After that, `docker compose`, the backend, the IdP, `verify_local.sh` and the two OIDC self-check scripts read it automatically; no environment variables need to be set manually. Values already injected into the system environment take precedence; for a temporary override, export the variable directly. On a new machine or for a new developer, only the local `.env` differs; all other committed configuration stays the same.

> ⚠️ **`.env` is not distributed with the code; every environment must create and fill its own**: after cloning to a new machine, changing developer, CI or production, you must re-run `cp .env.example .env` and fill in real values — only the template `.env.example` is committed, and database data files are not committed either. Do not assume that "the admin account already exists in the database" means `DSH_OIDC_BOOTSTRAP_PASSWORD` is unnecessary: the IdP seeds the account on first start using its **plaintext** value, while the database stores only an irreversible PBKDF2 hash that cannot be reversed. The OIDC self-check and push-link verification scripts need the plaintext password to log in and obtain a token, so the value in the local `.env` **must match the admin password in the database**. After the first account creation, changing `.env` does not overwrite the existing password; to change it you must update the database directly.

**Option 2: system environment variables** (when you prefer not to use a file) — on Windows use `setx` (restart the terminal afterwards); on Linux/macOS write to `~/.profile`; you can also set them in the IDE run configuration or override with `-Dxxx=...`.

| Variable | Purpose | Used by |
| --- | --- | --- |
| `DSH_DB_PASSWORD` | MySQL password | Compose, backend (local/it/verify), IdP, documentation examples |
| `DSH_REDIS_PASSWORD` | Redis password | Compose, backend (local/it) |
| `DSH_OIDC_BOOTSTRAP_PASSWORD` | Initial IdP admin password | IdP, `scripts/oidc-selfcheck.mjs`, `scripts/oidc-resource-e2e.mjs` |
| `DSH_ACCESS_TOKEN` | OIDC access token | `dsh-manager-backend/verify_local.sh` smoke test |

```bash
# Windows (restart the terminal afterwards)
setx DSH_DB_PASSWORD "<local MySQL password>"
setx DSH_REDIS_PASSWORD "<local Redis password>"
setx DSH_OIDC_BOOTSTRAP_PASSWORD "<initial admin password>"

# Linux / macOS
export DSH_DB_PASSWORD=... DSH_REDIS_PASSWORD=... DSH_OIDC_BOOTSTRAP_PASSWORD=...
```

All profiles (local / it / verify) connect to the local database; set `DSH_DB_PASSWORD` / `DSH_REDIS_PASSWORD` to the passwords of your local Docker containers. The repository no longer keeps dev/prod environments or environment-specific third-party keys.

> - The IdP creates the initial account only on first startup (`INSERT IGNORE`; it never overwrites an existing account). To change the password, update the database directly.
> - The self-check scripts automatically load the root `.env` and also read `OIDC_PASSWORD` or `DSH_OIDC_BOOTSTRAP_PASSWORD`. After replacing the IdP with Keycloak/dex, point `OIDC_ISSUER` / `OIDC_CLIENT_ID` / `OIDC_PASSWORD` at it.
> - Archived documentation (files marked "archived" under `external_docs/` and `requirements/`) describes the retired static-token login; token/password literals there are placeholders and must not be treated as usable credentials.

## Contributing & License

Issues and pull requests are welcome; please read the [Contributing Guide](CONTRIBUTING.en.md) before submitting, the community norms are in the [Code of Conduct](CODE_OF_CONDUCT.en.md), and version changes are recorded in the [Changelog](CHANGELOG.md). The project is released under the [MIT License](LICENSE). Attribution, versions and distribution boundaries for third-party services such as Centrifugo, Langfuse, MySQL and Redis are described in the [External Services guide](docs/EXTERNAL_SERVICES.md). Direct dependencies, versions, purposes and licenses for each module are listed in [DEPENDENCIES.md](DEPENDENCIES.md) (currently in Chinese). Please report security vulnerabilities privately as described in the [Security Policy](SECURITY.en.md); do not disclose them publicly.

## Acknowledgements

The client integration design was developed with reference to [misswell/deepseek-harness-desk](https://github.com/misswell/deepseek-harness-desk) (MIT). The dsh-manager server code is an independent implementation.
