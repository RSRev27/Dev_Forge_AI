# DevForge AI API Design

Base backend URL for local development:

```text
http://localhost:8080
```

When `DEVFORGE_API_KEY` is configured, include this header:

```text
X-DevForge-Api-Key: <your DEVFORGE_API_KEY value>
```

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

## Conversation Modes

- `NEW_CHAT`: backend creates or uses a fresh conversation context.
- `SAME_CHAT`: backend keeps the supplied `conversationId` internal and lets the Python worker reuse conversation memory where supported.

The frontend stores conversation IDs internally and does not display them.
