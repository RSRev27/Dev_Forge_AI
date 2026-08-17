# DevForge AI Architecture

DevForge AI is a local multi-node AI inference platform.

## Components

- Spring Boot backend: control plane for workers, heartbeats, task queue, scheduling, conversations, and persistence.
- Python ai-services worker: registers with the backend, sends heartbeats, polls for tasks, calls Ollama, and reports results.
- React frontend: user interface for prompt submission, task results, and worker dashboard.
- MySQL: persistent storage for workers, tasks, conversations, supported models, and worker execution history.
- Ollama: local model runtime used by the Python worker.

## Diagram

```mermaid
flowchart LR
    FE["React Frontend<br/>(chat UI, worker dashboard)"]

    subgraph controlplane ["Control Plane"]
        BE["Spring Boot Backend<br/>(tasks, workers, conversations)"]
        DB[("MySQL")]
    end

    subgraph inference ["Inference Node"]
        W["Python ai-services Worker"]
        OL["Ollama"]
    end

    FE -- "REST + JWT bearer token<br/>/api/tasks, /api/workers,<br/>/api/conversations, /api/users" --> BE
    BE -- "persists tasks, workers,<br/>conversations, users" --> DB
    W -- "API key: register / heartbeat /<br/>poll /api/worker/tasks/next" --> BE
    W -- "GET /api/conversations/{id}<br/>(prior turns for context)" --> BE
    W -- "chat completion" --> OL
    OL -- "model response" --> W
    W -- "complete / fail task" --> BE
```

The worker is stateless between turns: it never keeps conversation history in
memory. Every time it handles a task that belongs to a conversation, it calls
`GET /api/conversations/{id}` to rebuild the message list from the completed
tasks already persisted in MySQL. This is what lets multi-turn context survive
a worker restart and lets any worker in the fleet pick up the next turn of a
conversation started by a different worker.

## Runtime Flow

1. Backend starts and connects to MySQL.
2. Python worker starts with a FastAPI lifespan handler.
3. Worker registers at `POST /api/workers/register`.
4. Worker sends heartbeat to `POST /api/workers/{id}/heartbeat`.
5. Frontend reads workers from `GET /api/workers` and conversations from `GET /api/conversations`.
6. User submits a prompt through `POST /api/tasks`.
7. Backend stores the task as `QUEUED`, creating a new conversation row if this is a new chat.
8. Worker polls `POST /api/worker/tasks/next`.
9. Backend assigns a compatible queued task and increments worker load.
10. Worker marks the task started, fetches prior turns via `GET /api/conversations/{id}` when the task belongs to a conversation, calls Ollama with the full message history, then marks the task completed or failed.
11. Backend stores the result and decrements worker load.
12. Frontend refreshes task and conversation state and shows the readable AI response in the active conversation thread.

## Internal IDs

Task IDs, worker IDs, and conversation IDs are internal platform identifiers. The frontend uses them for state and API calls, but does not display them in the normal UI.

## Scheduling Rules

- Offline workers are never assigned tasks.
- Workers must support the requested model when a task specifies one.
- Lower current load is preferred.
- GPU or higher VRAM workers are preferred for large model names such as `13b`, `20b`, or `70b`.
- If a worker misses heartbeat for the configured timeout, it is marked `OFFLINE` and assigned/running tasks are requeued.

## Authentication And Authorization

Two separate mechanisms guard the backend, split by caller type:

| Caller | Path | Mechanism |
|---|---|---|
| Python worker (service account) | `/api/worker/**` | Shared `DEVFORGE_API_KEY` header |
| Human users (browser) | everything else | Per-user JWT in `Authorization: Bearer` |

Spring Security implements this as two ordered `SecurityFilterChain` beans. The worker keeps
the shared key because it is a machine with no user identity; this is why the Python worker
required no changes when login was introduced.

Users live in the `app_users` table with a BCrypt password hash and one of three roles:

| Role | Can do |
|---|---|
| `VIEWER` | Read conversations, tasks, and worker state |
| `OPERATOR` | Everything a viewer can, plus submit prompts and manage conversations |
| `ADMIN` | Everything, plus register/remove workers and manage users |

The bootstrap administrator is created at startup from `DEVFORGE_ADMIN_USERNAME` and
`DEVFORGE_ADMIN_PASSWORD`. There is deliberately **no default password**: if the password is
unset, no account is created at all, because a well-known default admin credential is the
first thing an attacker tries. The service also refuses to delete or demote the last remaining
administrator, which would otherwise lock everyone out of user management permanently.

The browser no longer receives `DEVFORGE_API_KEY`. Vite inlines environment variables into the
client bundle at build time, so the previous arrangement shipped the key that protected every
endpoint to anyone who opened devtools.

## Local Security Posture

The Docker Compose stack binds exposed ports to `127.0.0.1` by default. Custom app containers
run as non-root users, drop Linux capabilities, and use `no-new-privileges`. Backend and worker
CORS rules are limited to local frontend origins.

Real per-user login is a genuine improvement over a single shared key, but this is still local
hardening rather than a complete production security model. Explicitly **still missing**:

- TLS (tokens and passwords currently travel in plaintext over HTTP)
- Refresh-token rotation and server-side token revocation — a stolen token is valid until it expires
- Login rate limiting and account lockout, so password guessing is unthrottled
- Password reset and password-strength policy beyond an 8-character minimum
- Audit logging of privileged actions
- Key rotation, production secret management, and a completed Java dependency CVE scan

Do not expose these services publicly until those are addressed.
