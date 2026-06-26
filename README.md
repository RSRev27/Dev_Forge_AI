# DevForge AI

DevForge AI is a local multi-node AI inference platform:

- Spring Boot backend: control plane, workers, heartbeat, tasks, scheduling, database state
- Python ai-services worker: registers with the backend, polls tasks, calls Ollama/local model
- React frontend: dashboard for workers, prompts, task status, and readable AI responses
- MySQL: persistent platform state
- Ollama: local model runtime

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

The compose file has safe defaults. To customize ports, database credentials, worker capacity, or model names:

```powershell
copy .env.example .env
```

Then edit `.env`.

If you want predictable Compose resource names, uncomment `COMPOSE_PROJECT_NAME` in `.env`. Leave it commented when you want Docker Compose to derive a project name from the folder.

Default ports:

- Frontend: `5173`
- Backend: `8080`
- Python worker: `8001`
- Ollama: `11434`
- MySQL host port: `3307`

MySQL uses host port `3307` by default to avoid conflicts with local MySQL on `3306`. Inside Docker, the backend still connects to `mysql:3306`.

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
curl http://localhost:8080/api/workers
curl http://localhost:8080/api/tasks
```

## Local Development Commands

Backend:

```powershell
cd backend
.\mvnw.cmd test
```

Python worker:

```powershell
cd ai-services\node-worker
..\.venv\Scripts\python.exe -m pytest
```

Frontend:

```powershell
cd frontend
npm run build
npm run lint
```
