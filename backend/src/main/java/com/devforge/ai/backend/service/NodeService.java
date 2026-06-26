package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.MachineRegistrationRequest;
import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.exception.NodeNotFoundException;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import com.devforge.ai.backend.repository.WorkerDatabaseRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class NodeService {

    private final Map<String, WorkerNode> workerNodes = new ConcurrentHashMap<>();
    private final WorkerDatabaseRepository workerDatabaseRepository;

    public NodeService(WorkerDatabaseRepository workerDatabaseRepository) {
        this.workerDatabaseRepository = workerDatabaseRepository;
    }

    public WorkerNode registerNode(MachineRegistrationRequest request) {
        WorkerRegistrationRequest workerRequest = new WorkerRegistrationRequest(
                request.name(),
                request.host(),
                request.port(),
                request.cpuCores(),
                request.ramGb(),
                request.gpu(),
                request.vramGb(),
                List.of(),
                0,
                1
        );

        return registerWorker(workerRequest);
    }

    public WorkerNode registerWorker(WorkerRegistrationRequest request) {
        WorkerNode workerNode = new WorkerNode();

        workerNode.setName(request.name().trim());
        workerNode.setHost(request.host().trim());
        workerNode.setPort(request.port());
        workerNode.setCpuCores(request.cpuCores());
        workerNode.setRamGb(request.ramGb());
        workerNode.setGpu(normalizeGpuName(request.gpu()));
        workerNode.setVramGb(request.vramGb());
        workerNode.setSupportedModels(normalizeSupportedModels(request.supportedModels()));
        workerNode.setMaxConcurrentTasks(request.maxConcurrentTasks());
        workerNode.setCurrentLoad(request.currentLoad() == null ? 0 : request.currentLoad());
        workerNode.setStatus(WorkerStatus.ONLINE);

        saveWorker(workerNode);

        return workerNode;
    }
    
    public List<String> markInactiveNodesOffline(long timeoutSeconds) {
        LocalDateTime cutoffTime = LocalDateTime.now()
                .minusSeconds(timeoutSeconds);

        if (isDatabaseEnabled()) {
            return workerDatabaseRepository.markInactiveWorkersOffline(cutoffTime);
        }

        return workerNodes.values()
                .stream()
                .filter(node -> node.getLastHeartbeat() != null)
                .filter(node -> node.getLastHeartbeat().isBefore(cutoffTime))
                .peek(WorkerNode::markOffline)
                .map(WorkerNode::getId)
                .toList();
    }

    public List<WorkerNode> getAllNodes() {
        return getAllWorkers();
    }

    public List<WorkerNode> getAllWorkers() {
        if (isDatabaseEnabled()) {
            return workerDatabaseRepository.getAllWorkers();
        }

        return workerNodes.values()
                .stream()
                .toList();
    }

    public WorkerNode getNodeById(String id) {
        return getWorkerById(id);
    }

    public WorkerNode getWorkerById(String id) {
        if (isDatabaseEnabled()) {
            return workerDatabaseRepository.findById(id)
                    .orElseThrow(() -> new NodeNotFoundException(id));
        }

        WorkerNode workerNode = workerNodes.get(id);

        if (workerNode == null) {
            throw new NodeNotFoundException(id);
        }

        return workerNode;
    }

    public WorkerNode updateHeartbeat(String id) {
        WorkerNode workerNode = getWorkerById(id);
        workerNode.refreshHeartbeat();
        saveWorker(workerNode);

        return workerNode;
    }

    public void deleteNode(String id) {
        if (isDatabaseEnabled()) {
            boolean deleted = workerDatabaseRepository.deleteById(id);

            if (!deleted) {
                throw new NodeNotFoundException(id);
            }

            return;
        }

        WorkerNode removedNode = workerNodes.remove(id);

        if (removedNode == null) {
            throw new NodeNotFoundException(id);
        }
    }

    public void updateCurrentLoad(String id, int currentLoad) {
        WorkerNode workerNode = getWorkerById(id);
        workerNode.setCurrentLoad(currentLoad);
        saveWorker(workerNode);
    }

    private void saveWorker(WorkerNode workerNode) {
        if (isDatabaseEnabled()) {
            workerDatabaseRepository.save(workerNode);
            return;
        }

        workerNodes.put(workerNode.getId(), workerNode);
    }

    private boolean isDatabaseEnabled() {
        return workerDatabaseRepository.isEnabled();
    }

    private String normalizeGpuName(String gpu) {
        if (gpu == null || gpu.isBlank()) {
            return "NONE";
        }

        return gpu.trim();
    }

    private List<String> normalizeSupportedModels(List<String> supportedModels) {
        if (supportedModels == null) {
            return List.of();
        }

        return supportedModels.stream()
                .filter(model -> model != null && !model.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }
}
