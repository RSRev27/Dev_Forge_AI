# DevForge AI Sample Inputs

Use these JSON files with curl, Postman, or any REST client.

Examples:

```powershell
curl.exe -X POST http://localhost:8080/api/workers/register -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/worker-registration.json"
curl.exe -X POST http://localhost:8080/api/tasks -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/task-new-conversation.json"
curl.exe -X POST http://localhost:8080/api/worker/tasks/next -H "Content-Type: application/json" -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" --data-binary "@sample-input/worker-next-task.json"
```

Replace placeholder IDs before using:

- `replace-with-worker-id`
- `replace-with-existing-conversation-id`

Heartbeat endpoints do not require a body:

```powershell
curl.exe -X POST -H "X-DevForge-Api-Key: $env:DEVFORGE_API_KEY" http://localhost:8080/api/workers/<worker-id>/heartbeat
```
