package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.exception.InvalidTaskStateException;
import com.devforge.ai.backend.exception.NodeUnavailableException;
import com.devforge.ai.backend.exception.TaskNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.TaskStatus;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import com.devforge.ai.backend.repository.TaskDatabaseRepository;
import com.devforge.ai.backend.repository.WorkerDatabaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TaskServiceTest {

    private NodeService nodeService;
    private TaskService taskService;

    @BeforeEach
    void setUp() {
        WorkerDatabaseRepository workerDatabaseRepository = mock(WorkerDatabaseRepository.class);
        TaskDatabaseRepository taskDatabaseRepository = mock(TaskDatabaseRepository.class);
        when(workerDatabaseRepository.isEnabled()).thenReturn(false);
        when(taskDatabaseRepository.isEnabled()).thenReturn(false);

        nodeService = new NodeService(workerDatabaseRepository);
        taskService = new TaskService(nodeService, taskDatabaseRepository);
    }

    @Test
    void submitTaskNormalizesFieldsAndStartsNewConversationWhenNeeded() {
        AiTask task = taskService.submitTask(new TaskSubmissionRequest(
                "  hello  ",
                "chat",
                "  llama3.2  ",
                "  preferred-worker  ",
                "",
                "not-a-mode"
        ));

        assertEquals("hello", task.getPrompt());
        assertEquals("CHAT", task.getTaskType());
        assertEquals("llama3.2", task.getRequestedModel());
        assertEquals("preferred-worker", task.getPreferredNodeId());
        assertEquals("NEW_CHAT", task.getConversationMode());
        assertDoesNotThrow(() -> UUID.fromString(task.getConversationId()));
        assertEquals(TaskStatus.QUEUED, task.getStatus());
    }

    @Test
    void submitTaskCanContinueExistingConversation() {
        AiTask task = taskService.submitTask(new TaskSubmissionRequest(
                "follow up",
                "CHAT",
                null,
                null,
                "conversation-1",
                "same_chat"
        ));

        assertEquals("conversation-1", task.getConversationId());
        assertEquals("SAME_CHAT", task.getConversationMode());
    }

    @Test
    void assignNextTaskRequiresModelCompatibilityAndUpdatesWorkerLoad() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask task = submitTask("Explain Java", "llama3.2");

        Optional<AiTask> assignment = taskService.assignNextTaskToWorker(worker.getId());

        assertTrue(assignment.isPresent());
        assertEquals(task.getId(), assignment.get().getId());
        assertEquals(TaskStatus.ASSIGNED, assignment.get().getStatus());
        assertEquals(worker.getId(), assignment.get().getAssignedWorkerId());
        assertEquals(1, nodeService.getWorkerById(worker.getId()).getCurrentLoad());
        assertEquals(WorkerStatus.BUSY, nodeService.getWorkerById(worker.getId()).getStatus());
    }

    @Test
    void workerCannotReceiveUnsupportedModel() {
        WorkerNode worker = registerWorker("worker", List.of("tinyllama"), 1, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");

        assertTrue(taskService.assignNextTaskToWorker(worker.getId()).isEmpty());
    }

    @Test
    void schedulerPrefersLowerLoadWorker() {
        WorkerNode loaded = registerWorker("loaded", List.of("llama3.2"), 2, 0, 8, 1);
        WorkerNode available = registerWorker("available", List.of("llama3.2"), 2, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");

        assertTrue(taskService.assignNextTaskToWorker(loaded.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(available.getId()).isPresent());
    }

    @Test
    void schedulerPrefersGpuWorkerForLargeModelsWhenLoadIsEqual() {
        WorkerNode cpuWorker = registerWorker("cpu", List.of("llama2:13b"), 1, 0, 16, 0);
        WorkerNode gpuWorker = registerWorker("gpu", List.of("llama2:13b"), 1, 16, 16, 0);
        submitTask("Explain distributed inference", "llama2:13b");

        assertTrue(taskService.assignNextTaskToWorker(cpuWorker.getId()).isEmpty());
        Optional<AiTask> assignment = taskService.assignNextTaskToWorker(gpuWorker.getId());

        assertTrue(assignment.isPresent());
        assertEquals(gpuWorker.getId(), assignment.get().getAssignedWorkerId());
    }

    @Test
    void workerTaskLifecycleCompletesAndReducesLoad() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");
        AiTask assigned = taskService.assignNextTaskToWorker(worker.getId())
                .orElseThrow();
        AiTask running = taskService.markWorkerTaskStarted(assigned.getId());

        assertEquals(TaskStatus.RUNNING, running.getStatus());

        AiTask completed = taskService.completeTask(assigned.getId(), new TaskCompletionRequest("  done  "));

        assertEquals(TaskStatus.COMPLETED, completed.getStatus());
        assertEquals("done", completed.getResult());
        assertNotNull(completed.getCompletedAt());
        assertEquals(0, nodeService.getWorkerById(worker.getId()).getCurrentLoad());
        assertEquals(WorkerStatus.ONLINE, nodeService.getWorkerById(worker.getId()).getStatus());
    }

    @Test
    void workerTaskLifecycleFailsAndStoresError() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");
        AiTask assigned = taskService.assignNextTaskToWorker(worker.getId())
                .orElseThrow();
        taskService.markWorkerTaskStarted(assigned.getId());

        AiTask failed = taskService.failTask(assigned.getId(), new TaskFailureRequest("  boom  "));

        assertEquals(TaskStatus.FAILED, failed.getStatus());
        assertEquals("boom", failed.getErrorMessage());
        assertNotNull(failed.getCompletedAt());
    }

    @Test
    void requeuesTasksAssignedToUnavailableWorkers() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");
        AiTask assigned = taskService.assignNextTaskToWorker(worker.getId())
                .orElseThrow();
        taskService.markWorkerTaskStarted(assigned.getId());
        nodeService.getWorkerById(worker.getId()).markOffline();

        taskService.requeueUnavailableWorkerTasks();

        AiTask requeued = taskService.getTaskById(assigned.getId());
        assertEquals(TaskStatus.QUEUED, requeued.getStatus());
        assertNull(requeued.getAssignedWorkerId());
        assertNull(requeued.getStartedAt());
    }

    @Test
    void invalidTaskStateTransitionsThrow() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");
        AiTask task = taskService.assignNextTaskToWorker(worker.getId()).orElseThrow();
        taskService.markWorkerTaskStarted(task.getId());
        taskService.completeTask(task.getId(), new TaskCompletionRequest("done"));

        assertThrows(InvalidTaskStateException.class, () -> taskService.markWorkerTaskStarted(task.getId()));
        assertThrows(InvalidTaskStateException.class, () -> taskService.completeTask(task.getId(), new TaskCompletionRequest("again")));
    }

    @Test
    void unavailableWorkerCannotReceiveTask() {
        WorkerNode worker = registerWorker("offline", List.of("llama3.2"), 1, 0, 8, 0);
        worker.markOffline();
        submitTask("Explain Java", "llama3.2");

        assertThrows(NodeUnavailableException.class, () -> taskService.assignNextTaskToWorker(worker.getId()));
    }

    @Test
    void missingTaskThrows() {
        assertThrows(TaskNotFoundException.class, () -> taskService.getTaskById("missing"));
    }

    private WorkerNode registerWorker(
            String name,
            List<String> supportedModels,
            int maxConcurrentTasks,
            int vramGb,
            int ramGb,
            int currentLoad
    ) {
        return nodeService.registerWorker(new WorkerRegistrationRequest(
                name,
                name + ".local",
                8001,
                4,
                ramGb,
                vramGb > 0 ? "GPU" : "NONE",
                vramGb,
                supportedModels,
                currentLoad,
                maxConcurrentTasks
        ));
    }

    private AiTask submitTask(String prompt, String model) {
        return taskService.submitTask(new TaskSubmissionRequest(
                prompt,
                "CHAT",
                model,
                null,
                null,
                "NEW_CHAT"
        ));
    }
}
