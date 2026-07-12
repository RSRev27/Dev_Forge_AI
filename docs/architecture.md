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

    FE -- "REST: /api/tasks,<br/>/api/workers,<br/>/api/conversations" --> BE
    BE -- "persists tasks, workers,<br/>conversations" --> DB
    W -- "register / heartbeat /<br/>poll /api/worker/tasks/next" --> BE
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

## Local Security Posture

The Docker Compose stack binds exposed ports to `127.0.0.1` by default and requires a shared `DEVFORGE_API_KEY` for backend and worker-control API calls. Custom app containers run as non-root users, drop Linux capabilities, and use `no-new-privileges`. Backend and worker CORS rules are limited to local frontend origins.

This is local hardening, not a complete production security model. Do not expose these services publicly until user authentication, authorization, TLS, rate limiting, key rotation, production secret management, and a completed Java dependency CVE scan are added.
