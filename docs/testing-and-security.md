# Testing And Security Notes

## Test Commands

Backend:

```powershell
cd H:\devforge-ai\Dev_Forge_AI\backend
.\mvnw.cmd test
```

Python worker:

```powershell
cd H:\devforge-ai\Dev_Forge_AI\ai-services\node-worker
$env:COVERAGE_FILE='.coverage.local'
& ..\.venv\Scripts\python.exe -m pytest
```

Frontend:

```powershell
cd H:\devforge-ai\Dev_Forge_AI\frontend
npm run test:coverage
npm run lint
npm run build
npm audit --audit-level=moderate
```

Python dependency audit:

```powershell
cd H:\devforge-ai\Dev_Forge_AI\ai-services\node-worker
& ..\.venv\Scripts\python.exe -m pip_audit -r requirements.txt
```

## Coverage Gates

- Backend: JaCoCo enforces 100% line and instruction coverage for application logic.
- Python worker: pytest-cov enforces 100% statement and branch coverage.
- Frontend: Vitest/V8 coverage enforces 100% statements, branches, functions, and lines.

## Warning Cleanup

The Python worker uses FastAPI lifespan startup/shutdown instead of deprecated `@app.on_event` hooks. Endpoint tests use `httpx.ASGITransport` instead of `fastapi.testclient.TestClient`, so current deprecation warnings are avoided.

## Security Notes

- Docker Compose requires database passwords through `.env`.
- Docker Compose requires `DEVFORGE_API_KEY`; API clients send it with `X-DevForge-Api-Key`.
- Example secrets in `.env.example` are placeholders only.
- The MySQL seed script does not create a default admin user.
- Docker Compose binds host ports to `127.0.0.1`.
- Custom backend, frontend, and Python worker containers run as non-root users.
- Docker Compose drops Linux capabilities and sets `no-new-privileges` for custom app containers.
- Backend and worker CORS rules are limited to the local frontend origins and the headers/methods used by the app.
- The current app is intended for local development. The shared API key is a local hardening measure, not a replacement for production user authentication and authorization.

Before exposing DevForge AI beyond localhost, add user authentication, role-based authorization, TLS, production secret storage, key rotation, rate limiting, and a completed Java dependency CVE scan.
