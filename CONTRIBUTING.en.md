# Contributing Guide

Thank you for contributing to dsh-manager! This is a separated front-end/back-end client state management system. Issues, pull requests and documentation improvements are welcome. By participating, you agree to abide by the [Code of Conduct](CODE_OF_CONDUCT.en.md).

## Development Environment

- JDK 17, Maven 3.8+
- Node.js 18+ and pnpm (frontend)
- Docker / Docker Compose (MySQL, Redis, Centrifugo)
- IntelliJ IDEA (backend) and VS Code (frontend) are recommended.

### 1. Prepare credentials and base services

```bash
cp .env.example .env
# Fill in DSH_DB_PASSWORD / DSH_REDIS_PASSWORD /
# DSH_OIDC_BOOTSTRAP_PASSWORD / DSH_CENTRIFUGO_HMAC_SECRET / DSH_CENTRIFUGO_API_KEY
# as described in the README "Local Configuration & Credentials".
docker compose up -d
```

### 2. Start the backend

```bash
cd dsh-manager-backend
mvn spring-boot:run
```

Database initialization, the OIDC IdP (`dsh-oidc-sso`) and profiles are described in the backend README and `external_docs/`.

### 3. Start the frontend

```bash
cd dsh-manager-frontend
pnpm install
pnpm dev
```

API base URL, proxy and build configuration are described in the frontend README and `requirements/`.

## Testing

```bash
# Backend unit tests
cd dsh-manager-backend && mvn test

# Backend integration tests (separate database testdb_it; the dev database testdb is untouched)
mvn -Pit test

# Frontend type check, unit tests and build
cd dsh-manager-frontend
pnpm typecheck
pnpm test
pnpm build
```

Make sure the relevant tests and build pass before committing; add backend or frontend tests for new behavior.

## Commits and Pull Requests

1. Fork the repository and create a branch from the latest `main`, e.g. `feat/xxx`, `fix/xxx`, `docs/xxx`.
2. Commit messages should follow Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`, etc.).
3. Do not commit `.env`, real passwords in `application-local.yml`, `runtime/centrifugo/config.json`, `target/`, `node_modules/`, `dist/`, build artifacts or local data volumes.
4. In the PR description explain the goal, implementation, how you tested it, and whether it changes the database schema, configuration or API contracts; attach screenshots for UI changes.
5. When changing API contracts, database schema or deployment steps, update `external_docs/`, `requirements/` and the root README accordingly.

## Documentation Language

Docs are maintained in Chinese (default) and English (`*.en.md` / `docs/*.md`). When changing user-facing documentation, update both languages when possible; code comments should prioritize clarity and accuracy.

## Security Issues

Do not disclose vulnerabilities in public issues. Report them privately as described in the [Security Policy](SECURITY.en.md).

## Third-party Services

Versions, download, offline deployment and license boundaries for Centrifugo, Langfuse, MySQL and Redis are documented in the [External Services guide](docs/EXTERNAL_SERVICES.md).
