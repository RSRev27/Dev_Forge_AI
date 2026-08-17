# DevForge AI API Design

Base backend URL for local development:

```text
http://localhost:8080
```

## Authentication

There are two mechanisms, split by caller.

**Human users** log in and send a JWT on every request:

```text
Authorization: Bearer <token from /api/auth/login>
```

**The Python worker** is a service account and continues to use the shared key, which is
accepted only on `/api/worker/**`:

```text
X-DevForge-Api-Key: <your DEVFORGE_API_KEY value>
```

Log in to obtain a token:

```powershell
curl.exe -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" --data-binary "{\"username\": \"admin\", \"password\": \"<your admin password>\"}"
```

Read the signed-in profile:

```powershell
curl.exe -H "Authorization: Bearer $env:DEVFORGE_TOKEN" http://localhost:8080/api/auth/me
```

### Role Matrix

| Endpoint | Minimum role |
|---|---|
| `POST /api/auth/login`, `GET /api/health` | none (public) |
| All `GET` endpoints (tasks, workers, conversations) | `VIEWER` |
| `POST /api/tasks`, `PATCH`/`DELETE /api/conversations/**` | `OPERATOR` |
| `POST`/`DELETE /api/workers/**` and `/api/nodes/**` | `ADMIN` |
| `/api/users/**` | `ADMIN` |

A request with no token returns `401`; a valid token whose role is insufficient returns `403`.

### User Management (ADMIN only)

```powershell
curl.exe -H "Authorization: Bearer $env:DEVFORGE_TOKEN" http://localhost:8080/api/users
curl.exe -X POST http://localhost:8080/api/users -H "Content-Type: application/json" -H "Authorization: Bearer $env:DEVFORGE_TOKEN" --data-binary "{\"username\": \"alice\", \"password\": \"at-least-8-chars\", \"role\": \"OPERATOR\"}"
curl.exe -X PATCH http://localhost:8080/api/users/alice/role -H "Content-Type: application/json" -H "Authorization: Bearer $env:DEVFORGE_TOKEN" --data-binary "{\"role\": \"VIEWER\"}"
curl.exe -X DELETE -H "Authorization: Bearer $env:DEVFORGE_TOKEN" http://localhost:8080/api/users/alice
```

Deleting or demoting the last remaining `ADMIN` returns `409` rather than locking you out.

Every example below assumes the `Authorization` header is present.

## Worker Endpoints

Register a worker:

```powershell
curl.exe -X POST http://localhost:8080/api/workers/register -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/worker-registration.json"
```

List workers:

```powershell
curl.exe -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/workers
```

Get one worker:

```powershell
curl.exe -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/workers/<worker-id>
```

Heartbeat:

```powershell
curl.exe -X POST -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/workers/<worker-id>/heartbeat
```

Delete worker:

```powershell
curl.exe -X DELETE -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/workers/<worker-id>
```

## Task Endpoints

Create a new conversation task:

```powershell
curl.exe -X POST http://localhost:8080/api/tasks -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/task-new-conversation.json"
```

Continue an existing conversation:

```powershell
curl.exe -X POST http://localhost:8080/api/tasks -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/task-continue-conversation.json"
```

List tasks:

```powershell
curl.exe -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/tasks
```

Get one task:

```powershell
curl.exe -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/tasks/<task-id>
```

## Worker Polling Endpoints

Poll next task:

```powershell
curl.exe -X POST http://localhost:8080/api/worker/tasks/next -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/worker-next-task.json"
```

Mark started:

```powershell
curl.exe -X POST -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/worker/tasks/<task-id>/started
```

Mark completed:

```powershell
curl.exe -X POST http://localhost:8080/api/worker/tasks/<task-id>/completed -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/task-completed.json"
```

Mark failed:

```powershell
curl.exe -X POST http://localhost:8080/api/worker/tasks/<task-id>/failed -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/task-failed.json"
```

## Conversation Endpoints

List conversations (newest activity first):

```powershell
curl.exe -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/conversations
```

Get one conversation with its full task thread, oldest first:

```powershell
curl.exe -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/conversations/<conversation-id>
```

Rename a conversation:

```powershell
curl.exe -X PATCH http://localhost:8080/api/conversations/<conversation-id> -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "{\"title\": \"New title\"}"
```

Delete a conversation (also deletes its tasks and execution history):

```powershell
curl.exe -X DELETE -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/conversations/<conversation-id>
```

## Conversation Modes

- `NEW_CHAT`: backend creates a fresh conversation row and returns its id on the created task.
- `SAME_CHAT`: backend keeps the supplied `conversationId`. The Python worker rebuilds multi-turn
  context on every task by calling `GET /api/conversations/{id}` and replaying the completed
  turns to Ollama — conversation history is not cached in the worker process, so it survives
  worker restarts and works no matter which worker in the fleet picks up the next turn.

The frontend stores conversation IDs internally and does not display them.
