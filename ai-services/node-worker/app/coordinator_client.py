import httpx

from app.config import Settings
from app.models import MachineNode, NodeRegistrationRequest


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