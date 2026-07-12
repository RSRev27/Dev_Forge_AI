package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.ConversationDetail;
import com.devforge.ai.backend.dto.ConversationRenameRequest;
import com.devforge.ai.backend.dto.ConversationSummary;
import com.devforge.ai.backend.dto.MachineRegistrationRequest;
import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.TaskFailureRequest;
import com.devforge.ai.backend.dto.TaskStartRequest;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.dto.WorkerTaskNextRequest;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.TaskStatus;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import com.devforge.ai.backend.service.ConversationService;
import com.devforge.ai.backend.service.NodeService;
import com.devforge.ai.backend.service.TaskService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControllerUnitTest {

    @Test
    void taskControllerDelegatesAllTaskRoutes() {
        TaskService taskService = mock(TaskService.class);
        TaskController controller = new TaskController(taskService);
        AiTask task = task("task-1", TaskStatus.QUEUED);
        TaskSubmissionRequest submission = new TaskSubmissionRequest(
                "prompt",
                "CHAT",
                "llama3.2",
                null,
                null,
                "NEW_CHAT"
        );
        TaskStartRequest startRequest = new TaskStartRequest("worker-1");
        TaskCompletionRequest completionRequest = new TaskCompletionRequest("done");
        TaskFailureRequest failureRequest = new TaskFailureRequest("boom");

        when(taskService.submitTask(submission)).thenReturn(task);
        when(taskService.getAllTasks()).thenReturn(List.of(task));
        when(taskService.getTaskById("task-1")).thenReturn(task);
        when(taskService.getNextAssignedTaskForNode("worker-1")).thenReturn(Optional.of(task), Optional.empty());
        when(taskService.startTask("task-1", "worker-1")).thenReturn(task);
        when(taskService.completeTask("task-1", completionRequest)).thenReturn(task);
        when(taskService.failTask("task-1", failureRequest)).thenReturn(task);

        ResponseEntity<AiTask> created = controller.submitTask(submission);

        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals("/api/tasks/task-1", created.getHeaders().getLocation().toString());
        assertEquals(List.of(task), controller.getAllTasks().getBody());
        assertSame(task, controller.getTaskById("task-1").getBody());
        assertSame(task, controller.getNextAssignedTaskForNode("worker-1").getBody());
        assertEquals(HttpStatus.NO_CONTENT, controller.getNextAssignedTaskForNode("worker-1").getStatusCode());
        assertSame(task, controller.startTask("task-1", startRequest).getBody());
        assertSame(task, controller.completeTask("task-1", completionRequest).getBody());
        assertSame(task, controller.failTask("task-1", failureRequest).getBody());
        assertEquals("bad state", controller.handleIllegalState(new IllegalStateException("bad state")).getBody());
        assertEquals("bad arg", controller.handleIllegalArgument(new IllegalArgumentException("bad arg")).getBody());
    }

    @Test
    void nodeControllerDelegatesLegacyNodeRoutes() {
        NodeService nodeService = mock(NodeService.class);
        NodeController controller = new NodeController(nodeService);
        WorkerNode worker = worker("worker-1");
        MachineRegistrationRequest request = new MachineRegistrationRequest(
                "node",
                "localhost",
                8001,
                4,
                8,
                "NONE",
                0
        );

        when(nodeService.registerNode(request)).thenReturn(worker);
        when(nodeService.getAllNodes()).thenReturn(List.of(worker));
        when(nodeService.getNodeById("worker-1")).thenReturn(worker);
        when(nodeService.updateHeartbeat("worker-1")).thenReturn(worker);

        ResponseEntity<WorkerNode> created = controller.registerNode(request);

        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals("/api/nodes/worker-1", created.getHeaders().getLocation().toString());
        assertEquals(List.of(worker), controller.getAllNodes().getBody());
        assertSame(worker, controller.getNodeById("worker-1").getBody());
        assertSame(worker, controller.updateHeartbeat("worker-1").getBody());
        assertEquals(HttpStatus.NO_CONTENT, controller.deleteNode("worker-1").getStatusCode());
        verify(nodeService).deleteNode("worker-1");
    }

    @Test
    void workerControllerDelegatesWorkerRoutes() {
        NodeService nodeService = mock(NodeService.class);
        WorkerController controller = new WorkerController(nodeService);
        WorkerNode worker = worker("worker-1");
        WorkerRegistrationRequest request = new WorkerRegistrationRequest(
                "worker",
                "localhost",
                8001,
                4,
                8,
                "NONE",
                0,
                List.of("llama3.2"),
                0,
                1
        );

        when(nodeService.registerWorker(request)).thenReturn(worker);
        when(nodeService.getAllWorkers()).thenReturn(List.of(worker));
        when(nodeService.getWorkerById("worker-1")).thenReturn(worker);
        when(nodeService.updateHeartbeat("worker-1")).thenReturn(worker);

        ResponseEntity<WorkerNode> created = controller.registerWorker(request);

        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals("/api/workers/worker-1", created.getHeaders().getLocation().toString());
        assertEquals(List.of(worker), controller.getAllWorkers().getBody());
        assertSame(worker, controller.getWorkerById("worker-1").getBody());
        assertSame(worker, controller.updateHeartbeat("worker-1").getBody());
        assertEquals(HttpStatus.NO_CONTENT, controller.deleteWorker("worker-1").getStatusCode());
        verify(nodeService).deleteNode("worker-1");
    }

    @Test
    void workerTaskControllerDelegatesWorkerPollingRoutes() {
        TaskService taskService = mock(TaskService.class);
        WorkerTaskController controller = new WorkerTaskController(taskService);
        AiTask task = task("task-1", TaskStatus.ASSIGNED);
        WorkerTaskNextRequest nextRequest = new WorkerTaskNextRequest("worker-1");
        TaskCompletionRequest completionRequest = new TaskCompletionRequest("done");
        TaskFailureRequest failureRequest = new TaskFailureRequest("boom");

        when(taskService.assignNextTaskToWorker("worker-1")).thenReturn(Optional.of(task), Optional.empty());
        when(taskService.markWorkerTaskStarted("task-1")).thenReturn(task);
        when(taskService.completeTask("task-1", completionRequest)).thenReturn(task);
        when(taskService.failTask("task-1", failureRequest)).thenReturn(task);

        assertSame(task, controller.getNextTask(nextRequest).getBody());
        assertEquals(HttpStatus.NO_CONTENT, controller.getNextTask(nextRequest).getStatusCode());
        assertSame(task, controller.markTaskStarted("task-1").getBody());
        assertSame(task, controller.markTaskCompleted("task-1", completionRequest).getBody());
        assertSame(task, controller.markTaskFailed("task-1", failureRequest).getBody());
    }

    @Test
    void conversationControllerDelegatesAllConversationRoutes() {
        ConversationService conversationService = mock(ConversationService.class);
        ConversationController controller = new ConversationController(conversationService);
        AiTask task = task("task-1", TaskStatus.COMPLETED);
        ConversationSummary summary = new ConversationSummary(
                "conversation-1", "hello", null, null, 1, null
        );
        ConversationDetail detail = new ConversationDetail(
                "conversation-1", "hello", null, null, List.of(task)
        );
        ConversationRenameRequest renameRequest = new ConversationRenameRequest("renamed");

        when(conversationService.listConversations()).thenReturn(List.of(summary));
        when(conversationService.getConversation("conversation-1")).thenReturn(detail);
        when(conversationService.renameConversation("conversation-1", "renamed")).thenReturn(summary);

        assertEquals(List.of(summary), controller.listConversations().getBody());
        assertSame(detail, controller.getConversation("conversation-1").getBody());
        assertSame(summary, controller.renameConversation("conversation-1", renameRequest).getBody());
        assertEquals(HttpStatus.NO_CONTENT, controller.deleteConversation("conversation-1").getStatusCode());
        verify(conversationService).deleteConversation("conversation-1");
    }

    private AiTask task(String id, TaskStatus status) {
        return new AiTask(
                id,
                "prompt",
                "CHAT",
                "llama3.2",
                null,
                "conversation-1",
                "NEW_CHAT",
                "worker-1",
                status,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private WorkerNode worker(String id) {
        WorkerNode worker = new WorkerNode();
        worker.setId(id);
        worker.setName("worker");
        worker.setHost("localhost");
        worker.setPort(8001);
        worker.setCpuCores(4);
        worker.setRamGb(8);
        worker.setGpu("NONE");
        worker.setVramGb(0);
        worker.setSupportedModels(List.of("llama3.2"));
        worker.setStatus(WorkerStatus.ONLINE);
        return worker;
    }
}
