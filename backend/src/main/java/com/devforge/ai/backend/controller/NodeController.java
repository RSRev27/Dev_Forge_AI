package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.MachineRegistrationRequest;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.service.NodeService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/nodes")
public class NodeController {

    private final NodeService nodeService;

    public NodeController(NodeService nodeService) {
        this.nodeService = nodeService;
    }

    @PostMapping("/register")
    public ResponseEntity<WorkerNode> registerNode(
            @Valid @RequestBody MachineRegistrationRequest request
    ) {
        WorkerNode registeredNode = nodeService.registerNode(request);

        URI location = URI.create("/api/nodes/" + registeredNode.getId());

        return ResponseEntity
                .created(location)
                .body(registeredNode);
    }

    @GetMapping
    public ResponseEntity<List<WorkerNode>> getAllNodes() {
        return ResponseEntity.ok(nodeService.getAllNodes());
    }

    @GetMapping("/{id}")
    public ResponseEntity<WorkerNode> getNodeById(
            @PathVariable String id
    ) {
        return ResponseEntity.ok(nodeService.getNodeById(id));
    }

    @PostMapping("/{id}/heartbeat")
    public ResponseEntity<WorkerNode> updateHeartbeat(
            @PathVariable String id
    ) {
        return ResponseEntity.ok(nodeService.updateHeartbeat(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteNode(
            @PathVariable String id
    ) {
        nodeService.deleteNode(id);

        return ResponseEntity.noContent().build();
    }
}
