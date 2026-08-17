package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.ConversationDetail;
import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.service.ConversationService;
import com.devforge.ai.backend.service.NodeService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * Service-account endpoints for the Python worker.
 *
 * <p>These mirror operations that also exist for humans under {@code /api/workers/**} and
 * {@code /api/conversations/**}, but they live under {@code /api/worker/**} so they fall on the
 * API-key security chain. The worker has no user identity and therefore no JWT, while the
 * human-facing equivalents stay restricted to signed-in administrators.
 */
@RestController
@RequestMapping("/api/worker")
public class WorkerServiceController {

    private final NodeService nodeService;
    private final ConversationService conversationService;

    public WorkerServiceController(NodeService nodeService, ConversationService conversationService) {
        this.nodeService = nodeService;
        this.conversationService = conversationService;
    }

    @PostMapping("/register")
    public ResponseEntity<WorkerNode> registerWorker(
            @Valid @RequestBody WorkerRegistrationRequest request
    ) {
        WorkerNode worker = nodeService.registerWorker(request);

        return ResponseEntity
                .created(URI.create("/api/workers/" + worker.getId()))
                .body(worker);
    }

    @PostMapping("/heartbeat/{workerId}")
    public ResponseEntity<WorkerNode> heartbeat(@PathVariable String workerId) {
        return ResponseEntity.ok(nodeService.updateHeartbeat(workerId));
    }

    /** Lets the worker rebuild multi-turn context before calling the model. */
    @GetMapping("/conversations/{conversationId}")
    public ResponseEntity<ConversationDetail> getConversation(@PathVariable String conversationId) {
        return ResponseEntity.ok(conversationService.getConversation(conversationId));
    }
}
