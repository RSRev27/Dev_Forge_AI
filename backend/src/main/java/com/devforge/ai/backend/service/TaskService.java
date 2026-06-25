package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.exception.InvalidTaskStateException;
import com.devforge.ai.backend.exception.NodeUnavailableException;
import com.devforge.ai.backend.exception.TaskNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.MachineNode;
import com.devforge.ai.backend.model.TaskStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TaskService {

    private final Map<String, AiTask> tasks = new ConcurrentHashMap<>();
    private final NodeService nodeService;

    public TaskService(NodeService nodeService) {
        this.nodeService = nodeService;
    }

    public AiTask submitTask(TaskSubmissionRequest request) {
        AiTask task = new AiTask(
                request.prompt().trim(),
                normalizeTaskType(request.taskType()),
                normalizeOptionalValue(request.preferredNodeId())
        );

        tasks.put(task.getId(), task);
        assignTaskIfPossible(task);

        return task;
    }

    public List<AiTask> getAllTasks() {
        assignQueuedTasks();
        reassignStuckTasks();

        return tasks.values()
                .stream()
                .sorted(Comparator.comparing(AiTask::getCreatedAt).reversed())
                .toList();
    }

    public AiTask getTaskById(String id) {
        AiTask task = tasks.get(id);

        if (task == null) {
            throw new TaskNotFoundException(id);
        }

        return task;
    }

    public Optional<AiTask> getNextAssignedTaskForNode(String nodeId) {
        MachineNode node = nodeService.getNodeById(nodeId);

        if (!isNodeOnline(node)) {
            throw new NodeUnavailableException(nodeId);
        }

        return tasks.values()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.ASSIGNED)
                .filter(task -> nodeId.equals(task.getAssignedNodeId()))
                .min(Comparator.comparing(AiTask::getCreatedAt));
    }

    public AiTask startTask(String taskId, String nodeId) {
        AiTask task = getTaskById(taskId);
        MachineNode node = nodeService.getNodeById(nodeId);

        if (!isNodeOnline(node)) {
            throw new NodeUnavailableException(nodeId);
        }

        synchronized (task) {
            if (task.getStatus() == TaskStatus.COMPLETED || task.getStatus() == TaskStatus.FAILED) {
                throw new InvalidTaskStateException(
                        "Completed or failed tasks cannot be started again."
                );
            }

            if (task.getAssignedNodeId() != null && !task.getAssignedNodeId().equals(nodeId)) {
                throw new InvalidTaskStateException(
                        "Task is assigned to a different node."
                );
            }

            task.setAssignedNodeId(nodeId);
            task.setStatus(TaskStatus.RUNNING);
            task.setStartedAt(java.time.LocalDateTime.now());
        }

        return task;
    }

    public AiTask completeTask(String id, TaskCompletionRequest request) {
        AiTask task = getTaskById(id);

        synchronized (task) {
            verifyTaskCanBeUpdated(task);
            task.markCompleted(request.result().trim());
        }

        assignQueuedTasks();

        return task;
    }

    public AiTask failTask(String id, TaskFailureRequest request) {
        AiTask task = getTaskById(id);

        synchronized (task) {
            verifyTaskCanBeUpdated(task);
            task.markFailed(request.errorMessage().trim());
        }

        assignQueuedTasks();

        return task;
    }

    public void assignQueuedTasks() {
        tasks.values()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.QUEUED)
                .forEach(this::assignTaskIfPossible);
    }

    private void assignTaskIfPossible(AiTask task) {
        if (task.getStatus() != TaskStatus.QUEUED) {
            return;
        }

        Optional<MachineNode> selectedNode = selectBestOnlineNode(task.getPreferredNodeId());

        selectedNode.ifPresent(node -> {
            synchronized (task) {
                if (task.getStatus() == TaskStatus.QUEUED) {
                    task.assignToNode(node.getId());
                }
            }
        });
    }

    private Optional<MachineNode> selectBestOnlineNode(String preferredNodeId) {
        List<MachineNode> onlineNodes = nodeService.getAllNodes()
                .stream()
                .filter(this::isNodeOnline)
                .toList();

        if (onlineNodes.isEmpty()) {
            return Optional.empty();
        }

        if (preferredNodeId != null) {
            Optional<MachineNode> preferredNode = onlineNodes.stream()
                    .filter(node -> preferredNodeId.equals(node.getId()))
                    .findFirst();

            if (preferredNode.isPresent()) {
                return preferredNode;
            }
        }

        return onlineNodes.stream()
                .min((nodeA, nodeB) -> {
                    long activeA = countActiveTasksForNode(nodeA.getId());
                    long activeB = countActiveTasksForNode(nodeB.getId());

                    if (activeA != activeB) {
                        return Long.compare(activeA, activeB);
                    }

                    if (nodeA.getVramGb() != nodeB.getVramGb()) {
                        return Integer.compare(nodeB.getVramGb(), nodeA.getVramGb());
                    }

                    if (nodeA.getRamGb() != nodeB.getRamGb()) {
                        return Integer.compare(nodeB.getRamGb(), nodeA.getRamGb());
                    }

                    return Integer.compare(nodeB.getCpuCores(), nodeA.getCpuCores());
                });
    }

    private long countActiveTasksForNode(String nodeId) {
        return tasks.values()
                .stream()
                .filter(task ->
                        task.getStatus() == TaskStatus.ASSIGNED ||
                        task.getStatus() == TaskStatus.RUNNING
                )
                .filter(task -> nodeId.equals(task.getAssignedNodeId()))
                .count();
    }

    private boolean isNodeOnline(MachineNode node) {
        return node != null && "ONLINE".equalsIgnoreCase(node.getStatus());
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
    
    public void reassignStuckTasks() {
        tasks.values()
                .stream()
                .filter(task -> task.getStatus() == TaskStatus.ASSIGNED)
                .forEach(task -> {
                    MachineNode assignedNode = nodeService.getNodeById(task.getAssignedNodeId());

                    if (isNodeOnline(assignedNode)) {
                        return;
                    }

                    Optional<MachineNode> newNode = selectBestOnlineNode(task.getPreferredNodeId());

                    newNode.ifPresent(node -> {
                        synchronized (task) {
                            if (task.getStatus() == TaskStatus.ASSIGNED) {
                                task.setAssignedNodeId(node.getId());
                                task.setUpdatedAt(LocalDateTime.now());
                            }
                        }
                    });
                });
    }
}