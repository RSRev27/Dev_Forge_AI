# DevForge AI Architecture

DevForge AI is a local multi-node AI inference platform.

## Components

- Spring Boot backend: control plane for workers, heartbeats, task queue, scheduling, conversations, and persistence.
- Python ai-services worker: registers with the backend, sends heartbeats, polls for tasks, calls Ollama, and reports results.
- React frontend: user interface for prompt submission, task results, and worker dashboard.
- MySQL: persistent storage for workers, tasks, conversations, supported models, and worker execution history.
- Ollama: local model runtime used by the Python worker.

## Runtime Flow

1. Backend starts and connects to MySQL.
2. Python worker starts with a FastAPI lifespan handler.
3. Worker registers at `POST /api/workers/register`.
4. Worker sends heartbeat to `POST /api/workers/{id}/heartbeat`.
5. Frontend reads workers from `GET /api/workers`.
6. User submits a prompt through `POST /api/tasks`.
7. Backend stores the task as `QUEUED`.
8. Worker polls `POST /api/worker/tasks/next`.
9. Backend assigns a compatible queued task and increments worker load.
10. Worker marks task started, calls Ollama, then marks it completed or failed.
11. Backend stores the result and decrements worker load.
12. Frontend refreshes task state and shows the readable AI response.

## Internal IDs

Task IDs, worker IDs, and conversation IDs are internal platform identifiers. The frontend uses them for state and API calls, but does not display them in the normal UI.

## Scheduling Rules

- Offline workers are never assigned tasks.
- Workers must support the requested model when a task specifies one.
- Lower current load is preferred.
- GPU or higher VRAM workers are preferred for large model names such as `13b`, `20b`, or `70b`.
- If a worker misses heartbeat for the configured timeout, it is marked `OFFLINE` and assigned/running tasks are requeued.

## Local Security Posture

The Docker Compose stack binds exposed ports to `127.0.0.1` by default and requires a shared `DEVFORGE_API_KEY` for backend and worker-control API calls. Custom app containers run as non-root users, drop Linux capabilities, and use `no-new-privileges`. Backend and worker CORS rules are limited to local frontend origins.

This is local hardening, not a complete production security model. Do not expose these services publicly until user authentication, authorization, TLS, rate limiting, key rotation, production secret management, and a completed Java dependency CVE scan are added.
