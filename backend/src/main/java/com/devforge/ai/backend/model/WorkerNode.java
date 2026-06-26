package com.devforge.ai.backend.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class WorkerNode {

    private String id;
    private String name;
    private String host;
    private int port;
    private int cpuCores;
    private int ramGb;
    private String gpu;
    private int vramGb;
    private List<String> supportedModels;
    private int currentLoad;
    private int maxConcurrentTasks;
    private WorkerStatus status;
    private LocalDateTime registeredAt;
    private LocalDateTime lastHeartbeat;

    public WorkerNode() {
        LocalDateTime now = LocalDateTime.now();

        this.id = UUID.randomUUID().toString();
        this.supportedModels = new ArrayList<>();
        this.currentLoad = 0;
        this.maxConcurrentTasks = 1;
        this.status = WorkerStatus.ONLINE;
        this.registeredAt = now;
        this.lastHeartbeat = now;
    }

    public void refreshHeartbeat() {
        this.lastHeartbeat = LocalDateTime.now();
        refreshStatusFromLoad();
    }

    public void markOffline() {
        this.status = WorkerStatus.OFFLINE;
    }

    public void refreshStatusFromLoad() {
        if (currentLoad >= maxConcurrentTasks) {
            this.status = WorkerStatus.BUSY;
            return;
        }

        this.status = WorkerStatus.ONLINE;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public int getCpuCores() {
        return cpuCores;
    }

    public void setCpuCores(int cpuCores) {
        this.cpuCores = cpuCores;
    }

    public int getRamGb() {
        return ramGb;
    }

    public void setRamGb(int ramGb) {
        this.ramGb = ramGb;
    }

    public String getGpu() {
        return gpu;
    }

    public void setGpu(String gpu) {
        this.gpu = gpu;
    }

    public int getVramGb() {
        return vramGb;
    }

    public void setVramGb(int vramGb) {
        this.vramGb = vramGb;
    }

    public List<String> getSupportedModels() {
        return supportedModels;
    }

    public void setSupportedModels(List<String> supportedModels) {
        this.supportedModels = supportedModels == null
                ? new ArrayList<>()
                : new ArrayList<>(supportedModels);
    }

    public int getCurrentLoad() {
        return currentLoad;
    }

    public void setCurrentLoad(int currentLoad) {
        this.currentLoad = Math.max(0, currentLoad);

        if (this.status != WorkerStatus.OFFLINE) {
            refreshStatusFromLoad();
        }
    }

    public int getMaxConcurrentTasks() {
        return maxConcurrentTasks;
    }

    public void setMaxConcurrentTasks(int maxConcurrentTasks) {
        this.maxConcurrentTasks = Math.max(1, maxConcurrentTasks);

        if (this.status != WorkerStatus.OFFLINE) {
            refreshStatusFromLoad();
        }
    }

    public WorkerStatus getStatus() {
        return status;
    }

    public void setStatus(WorkerStatus status) {
        this.status = status;
    }

    public LocalDateTime getRegisteredAt() {
        return registeredAt;
    }

    public void setRegisteredAt(LocalDateTime registeredAt) {
        this.registeredAt = registeredAt;
    }

    public LocalDateTime getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void setLastHeartbeat(LocalDateTime lastHeartbeat) {
        this.lastHeartbeat = lastHeartbeat;
    }
}
