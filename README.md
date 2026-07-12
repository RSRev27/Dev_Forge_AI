# DevForge AI

DevForge AI is a local multi-node AI inference platform:

- Spring Boot backend: control plane, workers, heartbeat, tasks, scheduling, database state
- Python ai-services worker: registers with the backend, polls tasks, calls Ollama/local model
- React frontend: dashboard for workers, prompts, task status, and readable AI responses
- MySQL: persistent platform state
- Ollama: local model runtime

## Architecture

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

The worker never caches conversation history in memory. Each turn, it fetches
the conversation's completed tasks from the backend to rebuild context before
calling Ollama, so multi-turn chats survive worker restarts and can be picked
up by any worker in the fleet. See `docs/architecture.md` for the full runtime
flow and scheduling rules.

## Required Installation

For the Docker path, install only:

1. Docker Desktop
2. Docker Compose v2, included with Docker Desktop
3. Git, optional but recommended for cloning the project

You do not need to install Java, Maven, Node.js, Python, MySQL, or Ollama locally when using Docker Compose. Those run inside containers.

On Windows, make sure Docker Desktop is running and using the WSL2 backend.

Check installation:

```powershell
docker --version
docker compose version
```

## Run The Whole Project

From the project folder:

```powershell
cd H:\devforge-ai\Dev_Forge_AI
copy .env.example .env
# Edit .env and replace the database password/API key placeholders.
docker compose up --build
```

Open the UI:

```text
http://localhost:5173
```

Stop the stack:

```powershell
docker compose down
```

Reset database and Ollama volumes:

```powershell
docker compose down -v
```

Use the reset command only when you intentionally want to delete local MySQL/Ollama data. It is also required after changing database usernames or passwords for an already-initialized Compose volume.

## Run From Any Folder

Use `--project-directory` and `-f` with the absolute project path:

```powershell
docker compose --project-directory H:\devforge-ai\Dev_Forge_AI -f H:\devforge-ai\Dev_Forge_AI\docker-compose.yml up --build
```

On macOS/Linux, use the same pattern with your project path:

```bash
docker compose --project-directory /path/to/Dev_Forge_AI -f /path/to/Dev_Forge_AI/docker-compose.yml up --build
```

## Optional Configuration

The compose file requires database passwords in `.env` and provides safe defaults for non-secret local settings. To customize ports, database credentials, worker capacity, or model names:

```powershell
copy .env.example .env
```

Then edit `.env`. Replace `DEVFORGE_DB_PASSWORD`, `DEVFORGE_DB_ROOT_PASSWORD`, and `DEVFORGE_API_KEY` before running Docker Compose.

If you want predictable Compose resource names, uncomment `COMPOSE_PROJECT_NAME` in `.env`. Leave it commented when you want Docker Compose to derive a project name from the folder.

Default ports:

- Frontend: `5173`
- Backend: `8080`
- Python worker: `8001`
- Ollama: `11434`
- MySQL host port: `3307`

Docker Compose binds these ports to `127.0.0.1` by default so the local development stack is not exposed to your network. The custom app containers also run as non-root users with dropped Linux capabilities.

MySQL uses host port `3307` by default to avoid conflicts with local MySQL on `3306`. Inside Docker, the backend still connects to `mysql:3306`.

Docker Compose also requires `DEVFORGE_API_KEY`. API clients should send it as:

```text
X-DevForge-Api-Key: <your DEVFORGE_API_KEY value>
```

## Pull The Ollama Model

Start the stack first:

```powershell
docker compose up --build
```

Then in another terminal:

```powershell
docker compose exec ollama ollama pull llama3.2
```

If you change `DEVFORGE_DEFAULT_MODEL` in `.env`, pull that model too.

## Useful Health Checks

```powershell
curl http://localhost:8080/actuator/health
curl http://localhost:8001/health
curl -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/workers
curl -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/tasks
```

## Documentation And Samples

- Architecture: `docs/architecture.md`
- API design and curl examples: `docs/api-design.md`
- Testing and security notes: `docs/testing-and-security.md`
- Reusable JSON request bodies: `sample-input/`

## Local Development Commands

Backend:

```powershell
cd backend
.\mvnw.cmd test
```

Python worker:

```powershell
cd ai-services\node-worker
$env:COVERAGE_FILE='.coverage.local'
& ..\.venv\Scripts\python.exe -m pytest
```

Frontend:

```powershell
cd frontend
npm run build
npm run lint
```
