package com.devforge.ai.backend.service;

import com.devforge.ai.backend.client.AiWorkerClient;
import com.devforge.ai.backend.client.AiWorkerClient.AiWorkerResponse;
import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.exception.InvalidTaskStateException;
import com.devforge.ai.backend.exception.TaskNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.MachineNode;
import com.devforge.ai.backend.model.NodeStatus;
import com.devforge.ai.backend.model.TaskStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.devforge.ai.backend.exception.NodeUnavailableException;


@Service
public class TaskService {

    private final Map<String, AiTask> tasks = new ConcurrentHashMap<>();
    private final NodeService nodeService;
    private final AiWorkerClient aiWorkerClient;

    public TaskService(NodeService nodeService, AiWorkerClient aiWorkerClient) {
        this.nodeService = nodeService;
        this.aiWorkerClient = aiWorkerClient;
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

        if (node == null) {
            throw new IllegalArgumentException("Node not found with id: " + nodeId);
        }

        if (node.getStatus() != NodeStatus.ONLINE.toString()) {
            throw new IllegalStateException("Selected node is not ONLINE.");
        }

        if (task.getStatus() != TaskStatus.QUEUED) {
            throw new IllegalStateException("Only QUEUED tasks can be started.");
        }

        task.setAssignedNodeId(node.getId());
        task.setStatus(TaskStatus.RUNNING);
        task.setStartedAt(LocalDateTime.now());

        tasks.put(task.getId(), task);

        try {
            AiWorkerResponse response = aiWorkerClient.processTask(node, task);

            task.setResult(response.result());
            task.setStatus(TaskStatus.COMPLETED);
            task.setCompletedAt(LocalDateTime.now());

            tasks.put(task.getId(), task);
            return task;

        } catch (Exception ex) {
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage("AI worker failed: " + ex.getMessage());
            task.setCompletedAt(LocalDateTime.now());

            tasks.put(task.getId(), task);
            return task;
        }
    }
    
    private boolean isNodeOnline(MachineNode node) {
        return "ONLINE".equalsIgnoreCase(node.getStatus());
    }

    public List<AiTask> getAllTasks() {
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

    public AiTask completeTask(
            String id,
            TaskCompletionRequest request
    ) {
        AiTask task = getTaskById(id);

        synchronized (task) {
            verifyTaskCanBeUpdated(task);
            task.markCompleted(request.result().trim());
        }

        return task;
    }

    public AiTask failTask(
            String id,
            TaskFailureRequest request
    ) {
        AiTask task = getTaskById(id);

        synchronized (task) {
            verifyTaskCanBeUpdated(task);
            task.markFailed(request.errorMessage().trim());
        }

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

        Optional<MachineNode> selectedNode =
                selectBestOnlineNode(task.getPreferredNodeId());

        selectedNode.ifPresent(node -> {
            synchronized (task) {
                if (task.getStatus() == TaskStatus.QUEUED) {
                    task.assignToNode(node.getId());
                }
            }
        });
    }

    private Optional<MachineNode> selectBestOnlineNode(
            String preferredNodeId
    ) {
        List<MachineNode> onlineNodes = nodeService.getAllNodes()
                .stream()
                .filter(node ->
                        "ONLINE".equalsIgnoreCase(node.getStatus())
                )
                .toList();

        if (preferredNodeId != null) {
            Optional<MachineNode> preferredNode = onlineNodes
                    .stream()
                    .filter(node ->
                            preferredNodeId.equals(node.getId())
                    )
                    .findFirst();

            if (preferredNode.isPresent()) {
                return preferredNode;
            }
        }

        return onlineNodes.stream()
                .max(Comparator
                        .comparingInt(MachineNode::getVramGb)
                        .thenComparingInt(MachineNode::getRamGb)
                        .thenComparingInt(MachineNode::getCpuCores)
                );
    }

	/*
	 * private void verifyTaskCanBeUpdated(AiTask task) { if (task.getStatus() ==
	 * TaskStatus.COMPLETED || task.getStatus() == TaskStatus.FAILED) {
	 * 
	 * throw new InvalidTaskStateException(
	 * "Task has already finished with status: " + task.getStatus() ); } }
	 */
    
    private void verifyTaskCanBeUpdated(AiTask task) {
        if (task.getStatus() != TaskStatus.ASSIGNED &&
                task.getStatus() != TaskStatus.RUNNING) {

            throw new InvalidTaskStateException(
                    "Task cannot be completed or failed because its current status is: "
                            + task.getStatus()
            );
        }
    }

    private String normalizeTaskType(String taskType) {
        return taskType
                .trim()
                .toUpperCase(Locale.ROOT);
    }

    private String normalizeOptionalValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}