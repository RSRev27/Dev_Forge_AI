from pydantic import BaseModel


class NodeRegistrationRequest(BaseModel):
    name: str
    host: str
    port: int
    cpuCores: int
    ramGb: int
    gpu: str
    vramGb: int


class MachineNode(BaseModel):
    id: str
    name: str
    host: str
    port: int
    cpuCores: int
    ramGb: int
    gpu: str
    vramGb: int
    status: str
    registeredAt: str | None = None
    lastHeartbeat: str | None = None