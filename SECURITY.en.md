# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability, please **do not** disclose it in a public issue, discussion or pull request. Report it privately via a GitHub private security advisory:

<https://github.com/sduwall/dsh-manager/security/advisories/new>

Include the affected version, reproduction steps, impact, possible exploit path and, if possible, a suggested fix. We will respond after confirmation and coordinate a fix and disclosure.

## Supported Versions

The `main` branch and the latest release are supported. During the 0.x phase, older versions are not guaranteed long-term maintenance.

## Credentials and Secrets

- The repository contains no real passwords, tokens or private keys; sensitive values are injected via environment variables or a local `.env`.
- Do not commit `.env`, real passwords in `application-local.yml` / `application-it.yml` / `application-verify.yml`, `dsh-manager-backend/runtime/centrifugo/config.json` (plaintext HMAC/API keys), or database data files.
- If a secret is found in commit history or logs, rotate it immediately (database, Redis, OIDC bootstrap password, Centrifugo HMAC/API keys, access tokens, etc.). Removing the file in the latest commit is not enough to purge history.
- In production, use strong random secrets, least-privilege database accounts, HTTPS and network isolation, and harden MySQL/Redis/Centrifugo per their official documentation.

## Third-party Components

Licenses and deployment notes for Centrifugo, Langfuse, MySQL and Redis are in the [External Services guide](docs/EXTERNAL_SERVICES.md). The Langfuse EE directories are under a commercial license; do not publicly distribute them or enable enterprise features without authorization.
