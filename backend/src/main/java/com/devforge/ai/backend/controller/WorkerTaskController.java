package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.WorkerTaskNextRequest;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/worker/tasks")
public class WorkerTaskController {

    private final TaskService taskService;

    public WorkerTaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping("/next")
    public ResponseEntity<AiTask> getNextTask(
            @Valid @RequestBody WorkerTaskNextRequest request
    ) {
        return taskService
                .assignNextTaskToWorker(request.workerId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{taskId}/started")
    public ResponseEntity<AiTask> markTaskStarted(
            @PathVariable String taskId
    ) {
        return ResponseEntity.ok(taskService.markWorkerTaskStarted(taskId));
    }

    @PostMapping("/{taskId}/completed")
    public ResponseEntity<AiTask> markTaskCompleted(
            @PathVariable String taskId,
            @Valid @RequestBody TaskCompletionRequest request
    ) {
        return ResponseEntity.ok(taskService.completeTask(taskId, request));
    }

    @PostMapping("/{taskId}/failed")
    public ResponseEntity<AiTask> markTaskFailed(
            @PathVariable String taskId,
            @Valid @RequestBody TaskFailureRequest request
    ) {
        return ResponseEntity.ok(taskService.failTask(taskId, request));
    }
}
