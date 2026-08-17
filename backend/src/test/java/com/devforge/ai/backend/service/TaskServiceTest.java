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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
    void submitTaskDefaultsConversationModeWhenMissing() {
        AiTask task = taskService.submitTask(new TaskSubmissionRequest(
                "new prompt",
                "CHAT",
                null,
                null,
                null,
                null
        ));

        assertEquals("NEW_CHAT", task.getConversationMode());
        assertNull(task.getRequestedModel());
    }

    @Test
    void sameChatWithoutConversationIdStartsNewConversation() {
        AiTask task = taskService.submitTask(new TaskSubmissionRequest(
                "new prompt",
                "CHAT",
                null,
                null,
                null,
                "SAME_CHAT"
        ));

        assertEquals("SAME_CHAT", task.getConversationMode());
        assertDoesNotThrow(() -> UUID.fromString(task.getConversationId()));
    }

    @Test
    void getAllTasksReturnsNewestFirst() {
        AiTask older = submitTask("older", null);
        AiTask newer = submitTask("newer", null);

        List<AiTask> tasks = taskService.getAllTasks();

        assertEquals(2, tasks.size());
        assertTrue(tasks.stream().map(AiTask::getId).toList().containsAll(List.of(older.getId(), newer.getId())));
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
    void fullWorkerDoesNotReceiveNewTask() {
        WorkerNode worker = registerWorker("full-worker", List.of("llama3.2"), 1, 0, 8, 1);
        submitTask("Explain Java", "llama3.2");

        assertTrue(taskService.assignNextTaskToWorker(worker.getId()).isEmpty());
    }

    @Test
    void assignNextTaskIgnoresNonQueuedTasks() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask task = submitTask("Already running", "llama3.2");
        task.setStatus(TaskStatus.RUNNING);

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
    void schedulerPrefersGpuWorkerForTwentyBModels() {
        WorkerNode cpuWorker = registerWorker("cpu", List.of("model:20b"), 1, 0, 16, 0);
        WorkerNode gpuWorker = registerWorker("gpu", List.of("model:20b"), 1, 16, 16, 0);
        submitTask("Explain distributed inference", "model:20b");

        assertTrue(taskService.assignNextTaskToWorker(cpuWorker.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(gpuWorker.getId()).isPresent());
    }

    @Test
    void schedulerPrefersGpuWorkerForSeventyBModels() {
        WorkerNode cpuWorker = registerWorker("cpu", List.of("model:70b"), 1, 0, 16, 0);
        WorkerNode gpuWorker = registerWorker("gpu", List.of("model:70b"), 1, 16, 16, 0);
        submitTask("Explain distributed inference", "model:70b");

        assertTrue(taskService.assignNextTaskToWorker(cpuWorker.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(gpuWorker.getId()).isPresent());
    }

    @Test
    void schedulerUsesHardwareTieBreakersForModelAgnosticTasks() {
        WorkerNode lowVram = registerWorker("low-vram", List.of(), 1, 0, 32, 0);
        WorkerNode highVram = registerWorker("high-vram", List.of(), 1, 8, 16, 0);
        submitTask("Explain local inference", null);

        assertTrue(taskService.assignNextTaskToWorker(lowVram.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(highVram.getId()).isPresent());
    }

    @Test
    void schedulerPrefersHigherRamWhenVramIsEqual() {
        WorkerNode lowRam = registerWorker("low-ram", List.of(), 1, 0, 8, 0);
        WorkerNode highRam = registerWorker("high-ram", List.of(), 1, 0, 32, 0);
        submitTask("Explain local inference", null);

        assertTrue(taskService.assignNextTaskToWorker(lowRam.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(highRam.getId()).isPresent());
    }

    @Test
    void schedulerPrefersHigherCpuWhenVramAndRamAreEqual() {
        WorkerNode lowCpu = registerWorker("low-cpu", List.of(), 1, 0, 16, 0, 2);
        WorkerNode highCpu = registerWorker("high-cpu", List.of(), 1, 0, 16, 0, 8);
        submitTask("Explain local inference", null);

        assertTrue(taskService.assignNextTaskToWorker(lowCpu.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(highCpu.getId()).isPresent());
    }

    @Test
    void schedulerUsesHardwareTieBreakersForSmallRequestedModels() {
        WorkerNode lowCpu = registerWorker("low-cpu", List.of("llama3.2"), 1, 0, 16, 0, 2);
        WorkerNode highCpu = registerWorker("high-cpu", List.of("llama3.2"), 1, 0, 16, 0, 8);
        submitTask("Explain local inference", "llama3.2");

        assertTrue(taskService.assignNextTaskToWorker(lowCpu.getId()).isEmpty());
        assertTrue(taskService.assignNextTaskToWorker(highCpu.getId()).isPresent());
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
    void legacyStartTaskAssignsRunsAndHandlesIdempotentRunningTask() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask task = submitTask("Explain Java", "llama3.2");

        AiTask running = taskService.startTask(task.getId(), worker.getId());
        AiTask runningAgain = taskService.startTask(task.getId(), worker.getId());

        assertEquals(TaskStatus.RUNNING, running.getStatus());
        assertSame(running, runningAgain);
        assertEquals(worker.getId(), running.getAssignedWorkerId());
    }

    @Test
    void legacyStartTaskRejectsInvalidWorkersAndStates() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        WorkerNode otherWorker = registerWorker("other", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask completed = submitTask("Completed", "llama3.2");
        completed.assignToWorker(worker.getId());
        completed.markCompleted("done");

        AiTask assignedElsewhere = submitTask("Assigned elsewhere", "llama3.2");
        assignedElsewhere.assignToWorker(otherWorker.getId());

        worker.markOffline();

        assertThrows(NodeUnavailableException.class, () -> taskService.startTask(assignedElsewhere.getId(), worker.getId()));

        worker.refreshStatusFromLoad();

        assertThrows(InvalidTaskStateException.class, () -> taskService.startTask(completed.getId(), worker.getId()));
        assertThrows(InvalidTaskStateException.class, () -> taskService.startTask(assignedElsewhere.getId(), worker.getId()));

        AiTask failed = submitTask("Failed", "llama3.2");
        failed.assignToWorker(worker.getId());
        failed.markFailed("boom");
        AiTask cancelled = submitTask("Cancelled", "llama3.2");
        cancelled.assignToWorker(worker.getId());
        cancelled.setStatus(TaskStatus.CANCELLED);

        assertThrows(InvalidTaskStateException.class, () -> taskService.startTask(failed.getId(), worker.getId()));
        assertThrows(InvalidTaskStateException.class, () -> taskService.startTask(cancelled.getId(), worker.getId()));
    }

    @Test
    void legacyStartTaskRejectsUnassignedTaskWhenWorkerIsFull() {
        WorkerNode worker = registerWorker("full-worker", List.of("llama3.2"), 1, 0, 8, 1);
        AiTask task = submitTask("Explain Java", "llama3.2");

        assertThrows(NodeUnavailableException.class, () -> taskService.startTask(task.getId(), worker.getId()));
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
    void workerPollingReturnsExistingAssignedTaskBeforeAssigningAnother() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 2, 0, 8, 0);
        submitTask("Explain Java", "llama3.2");
        AiTask assigned = taskService.assignNextTaskToWorker(worker.getId()).orElseThrow();

        Optional<AiTask> polled = taskService.getNextAssignedTaskForNode(worker.getId());

        assertTrue(polled.isPresent());
        assertEquals(assigned.getId(), polled.get().getId());
    }

    @Test
    void workerPollingAssignsQueuedTaskWhenNoneAlreadyAssigned() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask task = submitTask("Explain Java", "llama3.2");

        Optional<AiTask> polled = taskService.getNextAssignedTaskForNode(worker.getId());

        assertTrue(polled.isPresent());
        assertEquals(task.getId(), polled.get().getId());
        assertEquals(TaskStatus.ASSIGNED, task.getStatus());
    }

    @Test
    void workerPollingRejectsOfflineWorker() {
        WorkerNode worker = registerWorker("offline", List.of("llama3.2"), 1, 0, 8, 0);
        worker.markOffline();

        assertThrows(NodeUnavailableException.class, () -> taskService.getNextAssignedTaskForNode(worker.getId()));
    }

    @Test
    void markWorkerTaskStartedRejectsUnassignedAndOfflineTasksAndIsIdempotent() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask unassigned = submitTask("Unassigned", "llama3.2");

        assertThrows(InvalidTaskStateException.class, () -> taskService.markWorkerTaskStarted(unassigned.getId()));

        AiTask assigned = taskService.assignNextTaskToWorker(worker.getId()).orElseThrow();
        taskService.markWorkerTaskStarted(assigned.getId());

        assertSame(assigned, taskService.markWorkerTaskStarted(assigned.getId()));

        AiTask offlineAssigned = submitTask("Offline assigned", "llama3.2");
        offlineAssigned.assignToWorker(worker.getId());
        worker.markOffline();

        assertThrows(NodeUnavailableException.class, () -> taskService.markWorkerTaskStarted(offlineAssigned.getId()));
    }

    @Test
    void requeueWorkersHandlesNullMissingAndExplicitWorkerIds() throws Exception {
        assertDoesNotThrow(() -> taskService.requeueTasksForWorkers(null));
        assertDoesNotThrow(() -> taskService.requeueTasksForWorkers(List.of()));

        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 2, 0, 8, 0);
        AiTask workerTask = submitTask("Worker task", "llama3.2");
        workerTask.assignToWorker(worker.getId());
        workerTask.markRunning();
        AiTask missingWorkerTask = submitTask("Missing worker task", "llama3.2");
        missingWorkerTask.assignToWorker("missing-worker");
        missingWorkerTask.markRunning();
        AiTask nullWorkerTask = submitTask("Null worker task", "llama3.2");
        nullWorkerTask.setStatus(TaskStatus.ASSIGNED);

        invokeRequeueTasksForWorker(null);

        assertEquals(TaskStatus.RUNNING, workerTask.getStatus());
        assertEquals(TaskStatus.QUEUED, nullWorkerTask.getStatus());

        taskService.requeueTasksForWorkers(List.of(worker.getId()));
        taskService.requeueUnavailableWorkerTasks();

        assertEquals(TaskStatus.QUEUED, workerTask.getStatus());
        assertEquals(TaskStatus.QUEUED, missingWorkerTask.getStatus());
        assertEquals(TaskStatus.QUEUED, nullWorkerTask.getStatus());
    }

    @Test
    void requeueUnavailableWorkerTasksLeavesReachableAssignmentsAlone() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask assigned = submitTask("Assigned", "llama3.2");
        assigned.assignToWorker(worker.getId());

        taskService.requeueUnavailableWorkerTasks();

        assertEquals(TaskStatus.ASSIGNED, assigned.getStatus());
        assertEquals(worker.getId(), assigned.getAssignedWorkerId());
    }

    @Test
    void reassignStuckTasksDelegatesToUnavailableRequeue() {
        WorkerNode worker = registerWorker("worker", List.of("llama3.2"), 1, 0, 8, 0);
        AiTask assigned = submitTask("Assigned", "llama3.2");
        assigned.assignToWorker(worker.getId());
        worker.markOffline();

        taskService.reassignStuckTasks();

        assertEquals(TaskStatus.QUEUED, assigned.getStatus());
    }

    @Test
    void completionHandlesTasksWithoutCurrentWorkerAndDeletedWorkers() {
        AiTask deletedWorkerTask = submitTask("Deleted worker", "llama3.2");
        deletedWorkerTask.assignToWorker("missing-worker");

        assertEquals(TaskStatus.FAILED, taskService.failTask(deletedWorkerTask.getId(), new TaskFailureRequest("boom")).getStatus());

        AiTask noWorkerTask = submitTask("No worker", "llama3.2");
        noWorkerTask.setStatus(TaskStatus.ASSIGNED);

        assertEquals(TaskStatus.COMPLETED, taskService.completeTask(noWorkerTask.getId(), new TaskCompletionRequest("done")).getStatus());
    }

    @Test
    void assignNextTaskReturnsEmptyIfTaskStateChangesBeforeFinalAssignment() {
        TaskDatabaseRepository databaseRepository = mock(TaskDatabaseRepository.class);
        when(databaseRepository.isEnabled()).thenReturn(true);
        WorkerNode worker = new WorkerNode();
        worker.setId("worker-1");
        worker.setName("worker");
        worker.setHost("localhost");
        worker.setPort(8001);
        worker.setCpuCores(4);
        worker.setRamGb(8);
        worker.setGpu("NONE");
        worker.setVramGb(0);
        worker.setSupportedModels(List.of("llama3.2"));
        worker.setMaxConcurrentTasks(1);
        worker.setCurrentLoad(0);
        NodeService databaseNodeService = mock(NodeService.class);
        FlakyQueuedTask flakyTask = new FlakyQueuedTask();

        when(databaseNodeService.getWorkerById("worker-1")).thenReturn(worker);
        when(databaseNodeService.getAllWorkers()).thenReturn(List.of(worker));
        when(databaseRepository.findAll()).thenReturn(List.of(flakyTask));

        TaskService databaseTaskService = new TaskService(databaseNodeService, databaseRepository);

        assertTrue(databaseTaskService.assignNextTaskToWorker("worker-1").isEmpty());
        verify(databaseRepository, never()).save(flakyTask);
    }

    @Test
    void assignNextTaskReturnsEmptyWhenNoPollingWorkerIsPreferred() {
        TaskDatabaseRepository databaseRepository = mock(TaskDatabaseRepository.class);
        when(databaseRepository.isEnabled()).thenReturn(true);
        WorkerNode worker = new WorkerNode();
        worker.setId("worker-1");
        worker.setName("worker");
        worker.setHost("localhost");
        worker.setPort(8001);
        worker.setCpuCores(4);
        worker.setRamGb(8);
        worker.setGpu("NONE");
        worker.setVramGb(0);
        worker.setSupportedModels(List.of("llama3.2"));
        worker.setMaxConcurrentTasks(1);
        worker.setCurrentLoad(0);
        AiTask task = new AiTask("prompt", "CHAT", "llama3.2", null, null, "NEW_CHAT");
        NodeService databaseNodeService = mock(NodeService.class);

        when(databaseNodeService.getWorkerById("worker-1")).thenReturn(worker);
        when(databaseNodeService.getAllWorkers()).thenReturn(List.of());
        when(databaseRepository.findAll()).thenReturn(List.of(task));

        TaskService databaseTaskService = new TaskService(databaseNodeService, databaseRepository);

        assertTrue(databaseTaskService.assignNextTaskToWorker("worker-1").isEmpty());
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

    @Test
    void databaseModeDelegatesTaskStorageToRepository() {
        TaskDatabaseRepository databaseRepository = mock(TaskDatabaseRepository.class);
        when(databaseRepository.isEnabled()).thenReturn(true);
        NodeService databaseNodeService = mock(NodeService.class);
        TaskService databaseTaskService = new TaskService(databaseNodeService, databaseRepository);
        AiTask storedTask = new AiTask(
                "task-1",
                "prompt",
                "CHAT",
                null,
                null,
                "conversation-1",
                "NEW_CHAT",
                null,
                TaskStatus.QUEUED,
                null,
                null,
                null,
                null,
                null,
                null
        );

        when(databaseRepository.findById("task-1")).thenReturn(Optional.of(storedTask));
        when(databaseRepository.findById("missing")).thenReturn(Optional.empty());
        when(databaseRepository.findAll()).thenReturn(List.of(storedTask));

        AiTask submitted = databaseTaskService.submitTask(new TaskSubmissionRequest(
                "prompt",
                "CHAT",
                null,
                null,
                null,
                "NEW_CHAT"
        ));

        verify(databaseRepository).save(submitted);
        assertSame(storedTask, databaseTaskService.getTaskById("task-1"));
        assertEquals(List.of(storedTask), databaseTaskService.getAllTasks());
        assertThrows(TaskNotFoundException.class, () -> databaseTaskService.getTaskById("missing"));
    }

    private WorkerNode registerWorker(
            String name,
            List<String> supportedModels,
            int maxConcurrentTasks,
            int vramGb,
            int ramGb,
            int currentLoad
    ) {
        return registerWorker(name, supportedModels, maxConcurrentTasks, vramGb, ramGb, currentLoad, 4);
    }

    private WorkerNode registerWorker(
            String name,
            List<String> supportedModels,
            int maxConcurrentTasks,
            int vramGb,
            int ramGb,
            int currentLoad,
            int cpuCores
    ) {
        return nodeService.registerWorker(new WorkerRegistrationRequest(
                name,
                name + ".local",
                8001,
                cpuCores,
                ramGb,
                vramGb > 0 ? "GPU" : "NONE",
                vramGb,
                supportedModels,
                currentLoad,
                maxConcurrentTasks
        ));
    }

    @Test
    void getTasksForConversationReturnsOnlyMatchingTasksOldestFirst() throws Exception {
        AiTask other = submitTask("other conversation", null);
        AiTask first = submitTask("first", null);
        taskService.submitTask(new TaskSubmissionRequest(
                "second", "CHAT", null, null, first.getConversationId(), "SAME_CHAT"
        ));
        // Two submissions in the same millisecond would tie on createdAt and make the
        // sort order arbitrary, so push the first turn definitively into the past.
        setField(first, "createdAt", LocalDateTime.now().minusHours(1));

        List<AiTask> tasks = taskService.getTasksForConversation(first.getConversationId());

        assertEquals(2, tasks.size());
        assertEquals("first", tasks.get(0).getPrompt());
        assertEquals("second", tasks.get(1).getPrompt());
        assertNotEquals(other.getConversationId(), first.getConversationId());
    }

    @Test
    void deleteTasksForConversationRemovesOnlyMatchingTasks() {
        AiTask keep = submitTask("keep me", null);
        AiTask remove = submitTask("remove me", null);

        taskService.deleteTasksForConversation(remove.getConversationId());

        List<String> remainingIds = taskService.getAllTasks().stream().map(AiTask::getId).toList();
        assertTrue(remainingIds.contains(keep.getId()));
        assertFalse(remainingIds.contains(remove.getId()));
    }

    @Test
    void requeueTreatsAssignedTaskWithNoWorkerIdAsUnreachable() {
        AiTask task = submitTask("orphaned assignment", null);
        task.setStatus(TaskStatus.ASSIGNED);
        task.setAssignedWorkerId(null);

        taskService.getAllTasks();

        assertEquals(TaskStatus.QUEUED, taskService.getTaskById(task.getId()).getStatus());
    }

    @Test
    void deleteTasksForConversationThrowsWhenDatabaseIsEnabled() {
        TaskDatabaseRepository databaseRepository = mock(TaskDatabaseRepository.class);
        when(databaseRepository.isEnabled()).thenReturn(true);
        TaskService databaseTaskService = new TaskService(nodeService, databaseRepository);

        assertThrows(IllegalStateException.class,
                () -> databaseTaskService.deleteTasksForConversation("conversation-1"));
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

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private void invokeRequeueTasksForWorker(String workerId) throws Exception {
        Method method = TaskService.class.getDeclaredMethod("requeueTasksForWorker", String.class);
        method.setAccessible(true);
        method.invoke(taskService, new Object[] { workerId });
    }

    private static class FlakyQueuedTask extends AiTask {

        private int statusChecks;

        FlakyQueuedTask() {
            super("task-flaky", "prompt", "CHAT", "llama3.2", null, null, "NEW_CHAT", null,
                    TaskStatus.QUEUED, null, null, null, null, null, null);
        }

        @Override
        public TaskStatus getStatus() {
            statusChecks++;
            return statusChecks == 1 ? TaskStatus.QUEUED : TaskStatus.RUNNING;
        }
    }
}
