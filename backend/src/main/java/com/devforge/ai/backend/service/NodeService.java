package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.MachineRegistrationRequest;
import com.devforge.ai.backend.exception.NodeNotFoundException;
import com.devforge.ai.backend.model.MachineNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.time.LocalDateTime;

@Service
public class NodeService {

    private final Map<String, MachineNode> nodes = new ConcurrentHashMap<>();

    public MachineNode registerNode(MachineRegistrationRequest request) {
        MachineNode machineNode = new MachineNode();

        machineNode.setName(request.name().trim());
        machineNode.setHost(request.host().trim());
        machineNode.setPort(request.port());
        machineNode.setCpuCores(request.cpuCores());
        machineNode.setRamGb(request.ramGb());
        machineNode.setGpu(normalizeGpuName(request.gpu()));
        machineNode.setVramGb(request.vramGb());

        nodes.put(machineNode.getId(), machineNode);

        return machineNode;
    }
    
    public void markInactiveNodesOffline(long timeoutSeconds) {
        LocalDateTime cutoffTime = LocalDateTime.now()
                .minusSeconds(timeoutSeconds);

        nodes.values()
                .stream()
                .filter(node -> node.getLastHeartbeat() != null)
                .filter(node -> node.getLastHeartbeat().isBefore(cutoffTime))
                .forEach(MachineNode::markOffline);
    }

    public List<MachineNode> getAllNodes() {
        return new ArrayList<>(nodes.values());
    }

    public MachineNode getNodeById(String id) {
        MachineNode machineNode = nodes.get(id);

        if (machineNode == null) {
            throw new NodeNotFoundException(id);
        }

        return machineNode;
    }

    public MachineNode updateHeartbeat(String id) {
        MachineNode machineNode = getNodeById(id);
        machineNode.refreshHeartbeat();

        return machineNode;
    }

    public void deleteNode(String id) {
        MachineNode removedNode = nodes.remove(id);

        if (removedNode == null) {
            throw new NodeNotFoundException(id);
        }
    }

    private String normalizeGpuName(String gpu) {
        if (gpu == null || gpu.isBlank()) {
            return "NONE";
        }

        return gpu.trim();
    }
}