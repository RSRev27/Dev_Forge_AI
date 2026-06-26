package com.devforge.ai.backend.scheduler;

import com.devforge.ai.backend.service.NodeService;
import com.devforge.ai.backend.service.TaskService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NodeHealthMonitor {

    private final NodeService nodeService;
    private final TaskService taskService;
    private final long heartbeatTimeoutSeconds;

    public NodeHealthMonitor(
            NodeService nodeService,
            TaskService taskService,
            @Value("${devforge.nodes.heartbeat-timeout-seconds:60}")
            long heartbeatTimeoutSeconds
    ) {
        this.nodeService = nodeService;
        this.taskService = taskService;
        this.heartbeatTimeoutSeconds = heartbeatTimeoutSeconds;
    }

    @Scheduled(
            fixedDelayString = "${devforge.nodes.health-check-interval-ms:10000}"
    )
    public void checkForInactiveNodes() {
        taskService.requeueTasksForWorkers(
                nodeService.markInactiveNodesOffline(heartbeatTimeoutSeconds)
        );
    }
}
