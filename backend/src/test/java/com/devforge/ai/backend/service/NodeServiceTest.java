package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.MachineRegistrationRequest;
import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.exception.NodeNotFoundException;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import com.devforge.ai.backend.repository.WorkerDatabaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NodeServiceTest {

    private WorkerDatabaseRepository workerDatabaseRepository;
    private NodeService nodeService;

    @BeforeEach
    void setUp() {
        workerDatabaseRepository = mock(WorkerDatabaseRepository.class);
        when(workerDatabaseRepository.isEnabled()).thenReturn(false);
        nodeService = new NodeService(workerDatabaseRepository);
    }

    @Test
    void registerWorkerNormalizesInputAndStoresInMemory() {
        WorkerNode worker = nodeService.registerWorker(new WorkerRegistrationRequest(
                "  local-worker  ",
                "  127.0.0.1  ",
                8001,
                8,
                16,
                "  RTX 4090  ",
                24,
                List.of(" llama3.2 ", "", "llama3.2", "tinyllama"),
                null,
                2
        ));

        assertEquals("local-worker", worker.getName());
        assertEquals("127.0.0.1", worker.getHost());
        assertEquals("RTX 4090", worker.getGpu());
        assertEquals(List.of("llama3.2", "tinyllama"), worker.getSupportedModels());
        assertEquals(WorkerStatus.ONLINE, worker.getStatus());
        assertSame(worker, nodeService.getWorkerById(worker.getId()));
    }

    @Test
    void registerLegacyMachineNodeUsesWorkerDefaults() {
        WorkerNode node = nodeService.registerNode(new MachineRegistrationRequest(
                "machine",
                "localhost",
                9000,
                4,
                8,
                null,
                0
        ));

        assertEquals("NONE", node.getGpu());
        assertEquals(List.of(), node.getSupportedModels());
        assertEquals(1, node.getMaxConcurrentTasks());
        assertEquals(List.of(node), nodeService.getAllNodes());
        assertSame(node, nodeService.getNodeById(node.getId()));
    }

    @Test
    void registerWorkerHandlesNullModelsAndUpdatesCurrentLoad() {
        WorkerNode worker = nodeService.registerWorker(new WorkerRegistrationRequest(
                "worker",
                "localhost",
                8001,
                4,
                8,
                null,
                0,
                null,
                0,
                2
        ));

        nodeService.updateCurrentLoad(worker.getId(), 2);

        assertEquals(List.of(), worker.getSupportedModels());
        assertEquals("NONE", worker.getGpu());
        assertEquals(WorkerStatus.BUSY, nodeService.getWorkerById(worker.getId()).getStatus());
    }

    @Test
    void registerWorkerTrimsBlankGpuAndFiltersNullModels() {
        WorkerNode worker = nodeService.registerWorker(new WorkerRegistrationRequest(
                "worker",
                "localhost",
                8001,
                4,
                8,
                "   ",
                0,
                java.util.Arrays.asList(null, " llama3.2 ", " "),
                0,
                1
        ));

        assertEquals("NONE", worker.getGpu());
        assertEquals(List.of("llama3.2"), worker.getSupportedModels());
    }

    @Test
    void heartbeatRefreshesTimestampAndBusyStatusFromLoad() {
        WorkerNode worker = nodeService.registerWorker(workerRequest("worker", List.of("llama3.2"), 1));
        nodeService.updateCurrentLoad(worker.getId(), 1);

        LocalDateTime previousHeartbeat = worker.getLastHeartbeat();
        WorkerNode updated = nodeService.updateHeartbeat(worker.getId());

        assertTrue(updated.getLastHeartbeat().isAfter(previousHeartbeat)
                || updated.getLastHeartbeat().isEqual(previousHeartbeat));
        assertEquals(WorkerStatus.BUSY, updated.getStatus());
    }

    @Test
    void markInactiveNodesOfflineOnlyMarksExpiredWorkers() {
        WorkerNode stale = nodeService.registerWorker(workerRequest("stale", List.of(), 1));
        WorkerNode active = nodeService.registerWorker(workerRequest("active", List.of(), 1));
        WorkerNode unknownHeartbeat = nodeService.registerWorker(workerRequest("unknown-heartbeat", List.of(), 1));

        stale.setLastHeartbeat(LocalDateTime.now().minusSeconds(120));
        active.setLastHeartbeat(LocalDateTime.now());
        unknownHeartbeat.setLastHeartbeat(null);

        List<String> offlineIds = nodeService.markInactiveNodesOffline(60);

        assertEquals(List.of(stale.getId()), offlineIds);
        assertEquals(WorkerStatus.OFFLINE, stale.getStatus());
        assertEquals(WorkerStatus.ONLINE, active.getStatus());
        assertEquals(WorkerStatus.ONLINE, unknownHeartbeat.getStatus());
    }

    @Test
    void deleteUnknownWorkerThrows() {
        assertThrows(NodeNotFoundException.class, () -> nodeService.deleteNode("missing"));
    }

    @Test
    void deleteExistingWorkerRemovesItFromMemory() {
        WorkerNode worker = nodeService.registerWorker(workerRequest("worker", List.of("llama3.2"), 1));

        nodeService.deleteNode(worker.getId());

        assertThrows(NodeNotFoundException.class, () -> nodeService.getWorkerById(worker.getId()));
    }

    @Test
    void databaseModeDelegatesReadsAndWritesToRepository() {
        WorkerDatabaseRepository databaseRepository = mock(WorkerDatabaseRepository.class);
        when(databaseRepository.isEnabled()).thenReturn(true);

        NodeService databaseNodeService = new NodeService(databaseRepository);
        WorkerNode storedWorker = new WorkerNode();
        storedWorker.setId("worker-1");
        when(databaseRepository.findById("worker-1")).thenReturn(Optional.of(storedWorker));
        when(databaseRepository.deleteById("worker-1")).thenReturn(true);
        when(databaseRepository.getAllWorkers()).thenReturn(List.of(storedWorker));
        when(databaseRepository.markInactiveWorkersOffline(any())).thenReturn(List.of("worker-1"));

        WorkerNode registered = databaseNodeService.registerWorker(workerRequest("db-worker", List.of("mistral"), 2));

        assertNotNull(registered.getId());
        verify(databaseRepository).save(registered);
        assertSame(storedWorker, databaseNodeService.getWorkerById("worker-1"));
        assertEquals(List.of(storedWorker), databaseNodeService.getAllWorkers());
        assertEquals(List.of("worker-1"), databaseNodeService.markInactiveNodesOffline(60));

        databaseNodeService.deleteNode("worker-1");
        verify(databaseRepository).deleteById("worker-1");
    }

    @Test
    void databaseModeReportsMissingWorkerAndDeleteMisses() {
        WorkerDatabaseRepository databaseRepository = mock(WorkerDatabaseRepository.class);
        when(databaseRepository.isEnabled()).thenReturn(true);
        when(databaseRepository.findById("missing")).thenReturn(Optional.empty());
        when(databaseRepository.deleteById("missing")).thenReturn(false);

        NodeService databaseNodeService = new NodeService(databaseRepository);

        assertThrows(NodeNotFoundException.class, () -> databaseNodeService.getWorkerById("missing"));
        assertThrows(NodeNotFoundException.class, () -> databaseNodeService.deleteNode("missing"));
    }

    private WorkerRegistrationRequest workerRequest(String name, List<String> models, int maxConcurrentTasks) {
        return new WorkerRegistrationRequest(
                name,
                "localhost",
                8001,
                4,
                8,
                "NONE",
                0,
                models,
                0,
                maxConcurrentTasks
        );
    }
}
