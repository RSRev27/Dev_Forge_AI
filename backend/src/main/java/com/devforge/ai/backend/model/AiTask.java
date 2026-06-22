package com.devforge.ai.backend.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class AiTask {

	private final String id;
	private final String prompt;
	private final String taskType;
	private final String preferredNodeId;

	private String assignedNodeId;
	private TaskStatus status;
	private String result;
	private String errorMessage;
	private LocalDateTime startedAt;

	private final LocalDateTime createdAt;
	private LocalDateTime updatedAt;
	private LocalDateTime completedAt;

	public AiTask(String prompt, String taskType, String preferredNodeId) {
		LocalDateTime now = LocalDateTime.now();

		this.id = UUID.randomUUID().toString();
		this.prompt = prompt;
		this.taskType = taskType;
		this.preferredNodeId = preferredNodeId;
		this.status = TaskStatus.QUEUED;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public void markRunning() {
		this.status = TaskStatus.RUNNING;
		this.startedAt = LocalDateTime.now();
		this.updatedAt = this.startedAt;
	}

	public void assignToNode(String nodeId) {
		this.assignedNodeId = nodeId;
		this.status = TaskStatus.ASSIGNED;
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

	public String getPreferredNodeId() {
		return preferredNodeId;
	}

	public String getAssignedNodeId() {
		return assignedNodeId;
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

	public void setAssignedNodeId(String assignedNodeId) {
		this.assignedNodeId = assignedNodeId;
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