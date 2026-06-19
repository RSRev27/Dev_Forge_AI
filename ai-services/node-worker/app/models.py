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

class TaskResponse(BaseModel):
    id: str
    prompt: str | None = None
    taskType: str | None = None
    preferredNodeId: str | None = None
    assignedNodeId: str | None = None
    status: str
    createdAt: str | None = None
    startedAt: str | None = None
    completedAt: str | None = None
    updatedAt: str | None = None
    result: str | None = None
    errorMessage: str | None = None

class RunOnceResponse(BaseModel):
    status: str
    message: str
    taskId: str | None = None
    taskStatus: str | None = None
    
class WorkerExecutionRecord(BaseModel):
    taskId: str
    nodeId: str
    prompt: str | None = None
    taskType: str | None = None
    status: str
    startedAt: str
    completedAt: str | None = None
    durationMs: int | None = None
    resultPreview: str | None = None
    errorMessage: str | None = None