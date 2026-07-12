package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.exception.InvalidTaskStateException;
import com.devforge.ai.backend.exception.NodeNotFoundException;
import com.devforge.ai.backend.exception.NodeUnavailableException;
import com.devforge.ai.backend.exception.TaskNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.ConversationMode;
import com.devforge.ai.backend.model.TaskStatus;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import com.devforge.ai.backend.repository.TaskDatabaseRepository;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TaskService {

    private final Map<String, AiTask> tasks = new ConcurrentHashMap<>();
    private final NodeService nodeService;
    private final TaskDatabaseRepository taskDatabaseRepository;

    public TaskService(
            NodeService nodeService,
            TaskDatabaseRepository taskDatabaseRepository
    ) {
        this.nodeService = nodeService;
        this.taskDatabaseRepository = taskDatabaseRepository;
    }

    public AiTask submitTask(TaskSubmissionRequest request) {
        String conversationMode = normalizeConversationMode(request.conversationMode());
        String conversationId = normalizeOptionalValue(request.conversationId());

        if (ConversationMode.NEW_CHAT.name().equals(conversationMode) || conversationId == null) {
            conversationId = UUID.randomUUID().toString();
        }

        AiTask task = new AiTask(
                request.prompt().trim(),
                normalizeTaskType(request.taskType()),
                normalizeOptionalValue(request.requestedModel()),
                normalizeOptionalValue(request.preferredNodeId()),
                conversationId,
                conversationMode
        );

        saveTask(task);

        return task;
    }

    public List<AiTask> getAllTasks() {
        requeueUnavailableWorkerTasks();

        return getStoredTasks()
                .stream()
                .sorted(Comparator.comparing(AiTask::getCreatedAt).reversed())
                .toList();
    }

    public AiTask getTaskById(String id) {
        if (isDatabaseEnabled()) {
            return taskDatabaseRepository.findById(id)
                    .orElseThrow(() -> new TaskNotFoundException(id));
        }

        AiTask task = tasks.get(id);

        if (task == null) {
            throw new TaskNotFoundException(id);
        }

        return task;
    }

    public Optional<AiTask> getNextAssignedTaskForNode(String nodeId) {
        WorkerNode worker = nodeService.getNodeById(nodeId);

        if (!isWorkerReachable(worker)) {
            throw new NodeUnavailableException(nodeId);
        }

        Optional<AiTask> assignedTask = getStoredTasks()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.ASSIGNED || task.getStatus() == TaskStatus.RUNNING)
                .filter(task -> nodeId.equals(task.getAssignedWorkerId()))
                .min(Comparator.comparing(AiTask::getCreatedAt));

        return assignedTask.or(() -> assignNextTaskToWorker(nodeId));
    }

    public AiTask startTask(String taskId, String nodeId) {
        AiTask task = getTaskById(taskId);
        WorkerNode worker = nodeService.getNodeById(nodeId);

        if (!isWorkerReachable(worker)) {
            throw new NodeUnavailableException(nodeId);
        }

        synchronized (task) {
            if (task.getStatus() == TaskStatus.COMPLETED
                    || task.getStatus() == TaskStatus.FAILED
                    || task.getStatus() == TaskStatus.CANCELLED) {
                throw new InvalidTaskStateException(
                        "Completed, failed, or cancelled tasks cannot be started again."
                );
            }

            if (task.getAssignedWorkerId() != null && !task.getAssignedWorkerId().equals(nodeId)) {
                throw new InvalidTaskStateException("Task is assigned to a different worker.");
            }

            if (task.getStatus() == TaskStatus.RUNNING) {
                return task;
            }

            if (task.getAssignedWorkerId() == null && !canWorkerAcceptMoreTasks(worker)) {
                throw new NodeUnavailableException(nodeId);
            }

            task.setAssignedWorkerId(nodeId);
            task.markRunning();
            saveTask(task);
        }

        syncWorkerLoad(nodeId);

        return task;
    }

    public AiTask completeTask(String id, TaskCompletionRequest request) {
        AiTask task = getTaskById(id);
        String assignedWorkerId = task.getAssignedWorkerId();

        synchronized (task) {
            verifyTaskCanBeUpdated(task);
            task.markCompleted(request.result().trim());
            saveTask(task);
        }

        syncWorkerLoad(assignedWorkerId);
        requeueUnavailableWorkerTasks();

        return task;
    }

    public AiTask failTask(String id, TaskFailureRequest request) {
        AiTask task = getTaskById(id);
        String assignedWorkerId = task.getAssignedWorkerId();

        synchronized (task) {
            verifyTaskCanBeUpdated(task);
            task.markFailed(request.errorMessage().trim());
            saveTask(task);
        }

        syncWorkerLoad(assignedWorkerId);
        requeueUnavailableWorkerTasks();

        return task;
    }

    public void assignQueuedTasks() {
        requeueUnavailableWorkerTasks();
    }

    public List<AiTask> getTasksForConversation(String conversationId) {
        return getStoredTasks()
                .stream()
                .filter(task -> conversationId.equals(task.getConversationId()))
                .sorted(Comparator.comparing(AiTask::getCreatedAt))
                .toList();
    }

    public void deleteTasksForConversation(String conversationId) {
        if (isDatabaseEnabled()) {
            throw new IllegalStateException("In-memory conversation deletion is not available when the database is enabled.");
        }

        tasks.values().removeIf(task -> conversationId.equals(task.getConversationId()));
    }

    public Optional<AiTask> assignNextTaskToWorker(String workerId) {
        WorkerNode worker = nodeService.getWorkerById(workerId);

        if (!isWorkerReachable(worker)) {
            throw new NodeUnavailableException(workerId);
        }

        if (!canWorkerAcceptMoreTasks(worker)) {
            return Optional.empty();
        }

        Optional<AiTask> selectedTask = getStoredTasks()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.QUEUED)
                .filter(task -> isTaskSuitableForWorker(task, worker))
                .filter(task -> isPreferredPollingWorkerForTask(task, worker))
                .min(Comparator.comparing(AiTask::getCreatedAt));

        if (selectedTask.isEmpty()) {
            return Optional.empty();
        }

        AiTask task = selectedTask.get();

        synchronized (task) {
            if (task.getStatus() != TaskStatus.QUEUED || !canWorkerAcceptMoreTasks(worker)) {
                return Optional.empty();
            }

            task.assignToWorker(workerId);
            saveTask(task);
        }

        syncWorkerLoad(workerId);

        return Optional.of(task);
    }

    public AiTask markWorkerTaskStarted(String taskId) {
        AiTask task = getTaskById(taskId);
        String workerId = task.getAssignedWorkerId();

        if (workerId == null) {
            throw new InvalidTaskStateException("Task cannot be started because it is not assigned to a worker.");
        }

        WorkerNode worker = nodeService.getWorkerById(workerId);

        if (!isWorkerReachable(worker)) {
            throw new NodeUnavailableException(workerId);
        }

        synchronized (task) {
            if (task.getStatus() == TaskStatus.RUNNING) {
                return task;
            }

            if (task.getStatus() != TaskStatus.ASSIGNED) {
                throw new InvalidTaskStateException(
                        "Task cannot be started because its current status is: " + task.getStatus()
                );
            }

            task.markRunning();
            saveTask(task);
        }

        syncWorkerLoad(workerId);

        return task;
    }

    public void requeueTasksForWorkers(List<String> workerIds) {
        if (workerIds == null || workerIds.isEmpty()) {
            return;
        }

        workerIds.forEach(this::requeueTasksForWorker);
    }

    public void requeueUnavailableWorkerTasks() {
        getStoredTasks()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.ASSIGNED || task.getStatus() == TaskStatus.RUNNING)
                .map(AiTask::getAssignedWorkerId)
                .filter(workerId -> !isWorkerReachable(getWorkerOrNull(workerId)))
                .distinct()
                .forEach(this::requeueTasksForWorker);
    }

    public void reassignStuckTasks() {
        requeueUnavailableWorkerTasks();
    }

    private void requeueTasksForWorker(String workerId) {
        getStoredTasks()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.ASSIGNED || task.getStatus() == TaskStatus.RUNNING)
                .filter(task -> workerId == null
                        ? task.getAssignedWorkerId() == null
                        : workerId.equals(task.getAssignedWorkerId()))
                .forEach(task -> {
                    synchronized (task) {
                        if (task.getStatus() == TaskStatus.ASSIGNED || task.getStatus() == TaskStatus.RUNNING) {
                            task.requeue();
                            saveTask(task);
                        }
                    }
                });

        syncWorkerLoad(workerId);
    }

    private boolean isTaskSuitableForWorker(AiTask task, WorkerNode worker) {
        String requestedModel = normalizeOptionalValue(task.getRequestedModel());

        if (requestedModel == null) {
            return true;
        }

        return worker.getSupportedModels()
                .stream()
                .anyMatch(model -> requestedModel.equalsIgnoreCase(model));
    }

    private boolean isPreferredPollingWorkerForTask(AiTask task, WorkerNode worker) {
        List<WorkerNode> compatibleWorkers = nodeService.getAllWorkers()
                .stream()
                .filter(this::canWorkerAcceptMoreTasks)
                .filter(candidate -> isTaskSuitableForWorker(task, candidate))
                .toList();

        if (compatibleWorkers.isEmpty()) {
            return false;
        }

        WorkerNode bestWorker = compatibleWorkers.stream()
                .min((workerA, workerB) -> compareWorkersForTask(task, workerA, workerB))
                .orElse(worker);

        return worker.getId().equals(bestWorker.getId());
    }

    private int compareWorkersForTask(AiTask task, WorkerNode workerA, WorkerNode workerB) {
        if (workerA.getCurrentLoad() != workerB.getCurrentLoad()) {
            return Integer.compare(workerA.getCurrentLoad(), workerB.getCurrentLoad());
        }

        boolean preferGpu = shouldPreferGpu(task);

        if (preferGpu && hasGpu(workerA) != hasGpu(workerB)) {
            return hasGpu(workerA) ? -1 : 1;
        }

        if (workerA.getVramGb() != workerB.getVramGb()) {
            return Integer.compare(workerB.getVramGb(), workerA.getVramGb());
        }

        if (workerA.getRamGb() != workerB.getRamGb()) {
            return Integer.compare(workerB.getRamGb(), workerA.getRamGb());
        }

        return Integer.compare(workerB.getCpuCores(), workerA.getCpuCores());
    }

    private boolean shouldPreferGpu(AiTask task) {
        String requestedModel = normalizeOptionalValue(task.getRequestedModel());

        if (requestedModel == null) {
            return false;
        }

        String normalizedModel = requestedModel.toLowerCase(Locale.ROOT);

        return normalizedModel.contains("13b")
                || normalizedModel.contains("20b")
                || normalizedModel.contains("70b");
    }

    private boolean hasGpu(WorkerNode worker) {
        return worker.getVramGb() > 0;
    }

    private long countActiveTasksForWorker(String workerId) {
        return getStoredTasks()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.ASSIGNED || task.getStatus() == TaskStatus.RUNNING)
                .filter(task -> workerId.equals(task.getAssignedWorkerId()))
                .count();
    }

    private boolean canWorkerAcceptMoreTasks(WorkerNode worker) {
        return worker != null
                && worker.getStatus() != WorkerStatus.OFFLINE
                && worker.getCurrentLoad() < worker.getMaxConcurrentTasks();
    }

    private boolean isWorkerReachable(WorkerNode worker) {
        return worker != null && worker.getStatus() != WorkerStatus.OFFLINE;
    }

    private void verifyTaskCanBeUpdated(AiTask task) {
        if (task.getStatus() != TaskStatus.ASSIGNED && task.getStatus() != TaskStatus.RUNNING) {
            throw new InvalidTaskStateException(
                    "Task cannot be completed or failed because its current status is: " + task.getStatus()
            );
        }
    }

    private String normalizeTaskType(String taskType) {
        return taskType.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeOptionalValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    private String normalizeConversationMode(String conversationMode) {
        String normalizedMode = normalizeOptionalValue(conversationMode);

        if (normalizedMode == null) {
            return ConversationMode.NEW_CHAT.name();
        }

        try {
            return ConversationMode.valueOf(normalizedMode.toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException error) {
            return ConversationMode.NEW_CHAT.name();
        }
    }

    private void syncWorkerLoad(String workerId) {
        if (workerId == null) {
            return;
        }

        try {
            nodeService.updateCurrentLoad(workerId, (int) countActiveTasksForWorker(workerId));
        } catch (NodeNotFoundException ignored) {
            // A deleted worker should not prevent task state from advancing.
        }
    }

    private WorkerNode getWorkerOrNull(String workerId) {
        if (workerId == null) {
            return null;
        }

        try {
            return nodeService.getWorkerById(workerId);
        } catch (NodeNotFoundException exception) {
            return null;
        }
    }

    private void saveTask(AiTask task) {
        if (isDatabaseEnabled()) {
            taskDatabaseRepository.save(task);
            return;
        }

        tasks.put(task.getId(), task);
    }

    private List<AiTask> getStoredTasks() {
        if (isDatabaseEnabled()) {
            return taskDatabaseRepository.findAll();
        }

        return tasks.values()
                .stream()
                .toList();
    }

    private boolean isDatabaseEnabled() {
        return taskDatabaseRepository.isEnabled();
    }
}
