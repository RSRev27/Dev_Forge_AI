package com.devforge.ai.backend.scheduler;

import com.devforge.ai.backend.service.TaskService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TaskAssignmentMonitor {

    private final TaskService taskService;

    public TaskAssignmentMonitor(TaskService taskService) {
        this.taskService = taskService;
    }

    @Scheduled(
            fixedDelayString =
                    "${devforge.tasks.assignment-check-interval-ms:5000}"
    )
    public void assignQueuedTasks() {
        taskService.assignQueuedTasks();
    }
}