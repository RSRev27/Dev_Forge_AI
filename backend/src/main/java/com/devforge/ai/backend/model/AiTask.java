package com.devforge.ai.backend.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class AiTask {

	private final String id;
	private final String prompt;
	private final String taskType;
	private final String requestedModel;
	private final String preferredNodeId;
	private String conversationId;
	private String conversationMode;

	private String assignedWorkerId;
	private TaskStatus status;
	private String result;
	private String errorMessage;
	private LocalDateTime startedAt;

	private final LocalDateTime createdAt;
	private LocalDateTime updatedAt;
	private LocalDateTime completedAt;

	public AiTask(
			String prompt,
			String taskType,
			String requestedModel,
			String preferredNodeId,
			String conversationId,
			String conversationMode
	) {
		LocalDateTime now = LocalDateTime.now();

		this.id = UUID.randomUUID().toString();
		this.prompt = prompt;
		this.taskType = taskType;
		this.requestedModel = requestedModel;
		this.preferredNodeId = preferredNodeId;
		this.conversationId = conversationId;
		this.conversationMode = conversationMode == null ? "NEW_CHAT" : conversationMode;
		this.status = TaskStatus.QUEUED;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public AiTask(
			String id,
			String prompt,
			String taskType,
			String requestedModel,
			String preferredNodeId,
			String conversationId,
			String conversationMode,
			String assignedWorkerId,
			TaskStatus status,
			String result,
			String errorMessage,
			LocalDateTime createdAt,
			LocalDateTime startedAt,
			LocalDateTime completedAt,
			LocalDateTime updatedAt
	) {
		this.id = id;
		this.prompt = prompt;
		this.taskType = taskType;
		this.requestedModel = requestedModel;
		this.preferredNodeId = preferredNodeId;
		this.conversationId = conversationId;
		this.conversationMode = conversationMode == null ? "NEW_CHAT" : conversationMode;
		this.assignedWorkerId = assignedWorkerId;
		this.status = status == null ? TaskStatus.QUEUED : status;
		this.result = result;
		this.errorMessage = errorMessage;
		this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
		this.startedAt = startedAt;
		this.completedAt = completedAt;
		this.updatedAt = updatedAt == null ? this.createdAt : updatedAt;
	}

	public void markRunning() {
		this.status = TaskStatus.RUNNING;
		this.startedAt = LocalDateTime.now();
		this.updatedAt = this.startedAt;
	}

	public void assignToWorker(String workerId) {
		this.assignedWorkerId = workerId;
		this.status = TaskStatus.ASSIGNED;
		this.updatedAt = LocalDateTime.now();
	}

	public void assignToNode(String nodeId) {
		assignToWorker(nodeId);
	}

	public void requeue() {
		this.assignedWorkerId = null;
		this.status = TaskStatus.QUEUED;
		this.startedAt = null;
		this.updatedAt = LocalDateTime.now();
	}

	public void markCompleted(String result) {
		LocalDateTime now = LocalDateTime.now();

		this.result = result;
		this.errorMessage = null;
		this.status = TaskStatus.COMPLETED;
		this.updatedAt = now;
		this.completedAt = now;
	}

	public void markFailed(String errorMessage) {
		LocalDateTime now = LocalDateTime.now();

		this.errorMessage = errorMessage;
		this.status = TaskStatus.FAILED;
		this.updatedAt = now;
		this.completedAt = now;
	}

	public String getId() {
		return id;
	}

	public String getPrompt() {
		return prompt;
	}

	public String getTaskType() {
		return taskType;
	}

	public String getRequestedModel() {
		return requestedModel;
	}

	public String getPreferredNodeId() {
		return preferredNodeId;
	}

	public String getConversationId() {
		return conversationId;
	}

	public String getConversationMode() {
		return conversationMode;
	}

	public String getAssignedWorkerId() {
		return assignedWorkerId;
	}

	public String getAssignedNodeId() {
		return assignedWorkerId;
	}

	public TaskStatus getStatus() {
		return status;
	}

	public String getResult() {
		return result;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getUpdatedAt() {
		return updatedAt;
	}

	public LocalDateTime getCompletedAt() {
		return completedAt;
	}

	public LocalDateTime getStartedAt() {
		return startedAt;
	}

	public void setAssignedWorkerId(String assignedWorkerId) {
		this.assignedWorkerId = assignedWorkerId;
	}

	public void setAssignedNodeId(String assignedNodeId) {
		this.assignedWorkerId = assignedNodeId;
	}

	public void setConversationId(String conversationId) {
		this.conversationId = conversationId;
	}

	public void setConversationMode(String conversationMode) {
		this.conversationMode = conversationMode;
	}

	public void setStatus(TaskStatus status) {
		this.status = status;
	}

	public void setResult(String result) {
		this.result = result;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

	public void setStartedAt(LocalDateTime startedAt) {
		this.startedAt = startedAt;
	}

	public void setUpdatedAt(LocalDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}

	public void setCompletedAt(LocalDateTime completedAt) {
		this.completedAt = completedAt;
	}

}
