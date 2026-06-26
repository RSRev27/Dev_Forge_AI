package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.service.NodeService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/workers")
public class WorkerController {

    private final NodeService nodeService;

    public WorkerController(NodeService nodeService) {
        this.nodeService = nodeService;
    }

    @PostMapping("/register")
    public ResponseEntity<WorkerNode> registerWorker(
            @Valid @RequestBody WorkerRegistrationRequest request
    ) {
        WorkerNode registeredWorker = nodeService.registerWorker(request);

        URI location = URI.create("/api/workers/" + registeredWorker.getId());

        return ResponseEntity
                .created(location)
                .body(registeredWorker);
    }

    @GetMapping
    public ResponseEntity<List<WorkerNode>> getAllWorkers() {
        return ResponseEntity.ok(nodeService.getAllWorkers());
    }

    @GetMapping("/{id}")
    public ResponseEntity<WorkerNode> getWorkerById(
            @PathVariable String id
    ) {
        return ResponseEntity.ok(nodeService.getWorkerById(id));
    }

    @PostMapping("/{id}/heartbeat")
    public ResponseEntity<WorkerNode> updateHeartbeat(
            @PathVariable String id
    ) {
        return ResponseEntity.ok(nodeService.updateHeartbeat(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteWorker(
            @PathVariable String id
    ) {
        nodeService.deleteNode(id);

        return ResponseEntity.noContent().build();
    }
}
