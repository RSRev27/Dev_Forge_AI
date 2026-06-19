import httpx

from app.config import Settings
from app.models import MachineNode, NodeRegistrationRequest, TaskResponse


class CoordinatorClientError(Exception):
    pass


class CoordinatorClient:
    def __init__(self, settings: Settings):
        self.settings = settings

    async def register_node(self, request: NodeRegistrationRequest) -> MachineNode:
        url = f"{self.settings.coordinator_url}/api/nodes/register"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.post(url, json=request.model_dump())
                response.raise_for_status()
                return MachineNode(**response.json())

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error

    async def send_heartbeat(self, node_id: str) -> MachineNode:
        url = f"{self.settings.coordinator_url}/api/nodes/{node_id}/heartbeat"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.post(url)
                response.raise_for_status()
                return MachineNode(**response.json())

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error

    async def get_tasks(self) -> list[TaskResponse]:
        url = f"{self.settings.coordinator_url}/api/tasks"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.get(url)
                response.raise_for_status()
                return [TaskResponse(**task) for task in response.json()]

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error

    async def complete_task(self, task_id: str, result: str) -> TaskResponse:
        url = f"{self.settings.coordinator_url}/api/tasks/{task_id}/complete"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.post(
                    url,
                    json={"result": result},
                )
                response.raise_for_status()
                return TaskResponse(**response.json())

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error

    async def fail_task(self, task_id: str) -> TaskResponse:
        url = f"{self.settings.coordinator_url}/api/tasks/{task_id}/fail"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.post(url)
                response.raise_for_status()
                return TaskResponse(**response.json())

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error
            
    async def start_task(self, task_id: str, node_id: str) -> TaskResponse:
        url = f"{self.settings.coordinator_url}/api/tasks/{task_id}/start"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.post(
                    url,
                    json={"nodeId": node_id},
                )
                response.raise_for_status()
                return TaskResponse(**response.json())

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error