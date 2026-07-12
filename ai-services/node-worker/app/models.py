from pydantic import BaseModel


class NodeRegistrationRequest(BaseModel):
    name: str
    host: str
    port: int
    cpuCores: int
    ramGb: int
    gpu: str
    vramGb: int


class WorkerRegistrationRequest(NodeRegistrationRequest):
    supportedModels: list[str] = []
    currentLoad: int = 0
    maxConcurrentTasks: int = 1


class WorkerNode(BaseModel):
    id: str
    name: str
    host: str
    port: int
    cpuCores: int
    ramGb: int
    gpu: str
    vramGb: int
    supportedModels: list[str] = []
    currentLoad: int = 0
    maxConcurrentTasks: int = 1
    status: str
    registeredAt: str | None = None
    lastHeartbeat: str | None = None


class MachineNode(WorkerNode):
    pass


class TaskResponse(BaseModel):
    id: str
    prompt: str | None = None
    taskType: str | None = None
    requestedModel: str | None = None
    preferredNodeId: str | None = None
    conversationId: str | None = None
    conversationMode: str | None = None
    assignedWorkerId: str | None = None
    assignedNodeId: str | None = None
    status: str
    createdAt: str | None = None
    startedAt: str | None = None
    completedAt: str | None = None
    updatedAt: str | None = None
    result: str | None = None
    errorMessage: str | None = None

class ConversationDetail(BaseModel):
    id: str
    title: str | None = None
    createdAt: str | None = None
    updatedAt: str | None = None
    tasks: list[TaskResponse] = []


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
