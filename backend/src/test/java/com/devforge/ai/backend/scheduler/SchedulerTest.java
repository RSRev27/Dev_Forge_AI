package com.devforge.ai.backend.scheduler;

import com.devforge.ai.backend.service.NodeService;
import com.devforge.ai.backend.service.TaskService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SchedulerTest {

    @Test
    void healthMonitorMarksInactiveNodesAndRequeuesTheirTasks() {
        NodeService nodeService = mock(NodeService.class);
        TaskService taskService = mock(TaskService.class);
        when(nodeService.markInactiveNodesOffline(60)).thenReturn(List.of("worker-1"));

        new NodeHealthMonitor(nodeService, taskService, 60).checkForInactiveNodes();

        verify(taskService).requeueTasksForWorkers(List.of("worker-1"));
    }

    @Test
    void taskAssignmentMonitorDelegatesToTaskService() {
        TaskService taskService = mock(TaskService.class);

        new TaskAssignmentMonitor(taskService).assignQueuedTasks();

        verify(taskService).assignQueuedTasks();
    }
}
