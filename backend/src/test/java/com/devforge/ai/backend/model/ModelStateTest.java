package com.devforge.ai.backend.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelStateTest {

    @Test
    void workerStatusTracksLoadUnlessOffline() {
        WorkerNode worker = new WorkerNode();
        worker.setMaxConcurrentTasks(2);
        worker.setCurrentLoad(1);

        assertEquals(WorkerStatus.ONLINE, worker.getStatus());

        worker.setCurrentLoad(2);
        assertEquals(WorkerStatus.BUSY, worker.getStatus());

        worker.markOffline();
        worker.setCurrentLoad(0);
        worker.setMaxConcurrentTasks(4);
        assertEquals(WorkerStatus.OFFLINE, worker.getStatus());
    }

    @Test
    void workerDefensivelyCopiesSupportedModels() {
        List<String> models = new java.util.ArrayList<>(List.of("llama3.2"));
        WorkerNode worker = new WorkerNode();

        worker.setSupportedModels(models);
        models.add("tinyllama");

        assertEquals(List.of("llama3.2"), worker.getSupportedModels());

        worker.setSupportedModels(null);

        assertEquals(List.of(), worker.getSupportedModels());
    }

    @Test
    void aiTaskTransitionsSetExpectedTimestampsAndAliases() {
        AiTask task = new AiTask("prompt", "CHAT", null, null, "conv", null);

        task.assignToNode("worker-1");
        assertEquals("worker-1", task.getAssignedWorkerId());
        assertEquals("worker-1", task.getAssignedNodeId());
        assertEquals(TaskStatus.ASSIGNED, task.getStatus());

        task.markRunning();
        assertEquals(TaskStatus.RUNNING, task.getStatus());
        assertNotNull(task.getStartedAt());

        task.markCompleted("answer");
        assertEquals(TaskStatus.COMPLETED, task.getStatus());
        assertEquals("answer", task.getResult());
        assertNull(task.getErrorMessage());
        assertNotNull(task.getCompletedAt());

        task.requeue();
        assertEquals(TaskStatus.QUEUED, task.getStatus());
        assertNull(task.getAssignedWorkerId());
        assertNull(task.getStartedAt());
    }

    @Test
    void aiTaskDatabaseConstructorKeepsStoredState() {
        LocalDateTime now = LocalDateTime.now();
        AiTask task = new AiTask(
                "id",
                "prompt",
                "CHAT",
                null,
                "preferred",
                "conv",
                null,
                "worker",
                TaskStatus.RUNNING,
                "result",
                "error",
                now,
                now,
                now,
                now
        );

        assertEquals("id", task.getId());
        assertEquals("NEW_CHAT", task.getConversationMode());
        assertEquals(TaskStatus.RUNNING, task.getStatus());
        assertEquals(now, task.getCreatedAt());
        assertEquals(now, task.getUpdatedAt());

        AiTask defaultStatusTask = new AiTask(
                "id-2",
                "prompt",
                "CHAT",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        assertEquals(TaskStatus.QUEUED, defaultStatusTask.getStatus());
    }

    @Test
    void aiTaskSettersUpdateMutableState() {
        LocalDateTime now = LocalDateTime.now();
        AiTask task = new AiTask("prompt", "CHAT", null, null, "conv", "NEW_CHAT");

        task.setAssignedWorkerId("worker-1");
        task.setAssignedNodeId("worker-2");
        task.setConversationId("conversation-2");
        task.setConversationMode("SAME_CHAT");
        task.setStatus(TaskStatus.FAILED);
        task.setResult("answer");
        task.setErrorMessage("boom");
        task.setStartedAt(now);
        task.setUpdatedAt(now.plusSeconds(1));
        task.setCompletedAt(now.plusSeconds(2));

        assertEquals("worker-2", task.getAssignedWorkerId());
        assertEquals("conversation-2", task.getConversationId());
        assertEquals("SAME_CHAT", task.getConversationMode());
        assertEquals(TaskStatus.FAILED, task.getStatus());
        assertEquals("answer", task.getResult());
        assertEquals("boom", task.getErrorMessage());
        assertEquals(now, task.getStartedAt());
        assertEquals(now.plusSeconds(1), task.getUpdatedAt());
        assertEquals(now.plusSeconds(2), task.getCompletedAt());
    }

    @Test
    void legacyNodeStatusAndMachineNodeRemainAvailable() {
        assertArrayEquals(new NodeStatus[]{NodeStatus.ONLINE, NodeStatus.OFFLINE}, NodeStatus.values());
        assertEquals(NodeStatus.ONLINE, NodeStatus.valueOf("ONLINE"));

        MachineNode machineNode = new MachineNode();
        machineNode.setName("legacy-node");

        assertEquals("legacy-node", machineNode.getName());
    }
}
