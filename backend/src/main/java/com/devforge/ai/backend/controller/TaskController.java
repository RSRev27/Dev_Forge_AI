package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.TaskStartRequest;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping
    public ResponseEntity<AiTask> submitTask(
            @Valid @RequestBody TaskSubmissionRequest request
    ) {
        AiTask task = taskService.submitTask(request);

        URI location = URI.create("/api/tasks/" + task.getId());

        return ResponseEntity
                .created(location)
                .body(task);
    }

    @GetMapping
    public ResponseEntity<List<AiTask>> getAllTasks() {
        return ResponseEntity.ok(taskService.getAllTasks());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AiTask> getTaskById(@PathVariable String id) {
        return ResponseEntity.ok(taskService.getTaskById(id));
    }
    
    @GetMapping("/node/{nodeId}/next")
    public ResponseEntity<AiTask> getNextAssignedTaskForNode(
            @PathVariable String nodeId
    ) {
        return taskService
                .getNextAssignedTaskForNode(nodeId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<AiTask> startTask(
            @PathVariable String id,
            @RequestBody TaskStartRequest request
    ) {
        AiTask startedTask = taskService.startTask(id, request.nodeId());
        return ResponseEntity.ok(startedTask);
    }

    @PostMapping("/{id}/complete")
    public ResponseEntity<AiTask> completeTask(
            @PathVariable String id,
            @Valid @RequestBody TaskCompletionRequest request
    ) {
        return ResponseEntity.ok(taskService.completeTask(id, request));
    }

    @PostMapping("/{id}/fail")
    public ResponseEntity<AiTask> failTask(
            @PathVariable String id,
            @Valid @RequestBody TaskFailureRequest request
    ) {
        return ResponseEntity.ok(taskService.failTask(id, request));
    }
    
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<String> handleIllegalState(IllegalStateException ex) {
        return ResponseEntity.badRequest().body(ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(ex.getMessage());
    }
    
}