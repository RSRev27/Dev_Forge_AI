package com.devforge.ai.backend.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class MachineNode {

    private String id;
    private String name;
    private String host;
    private int port;
    private int cpuCores;
    private int ramGb;
    private String gpu;
    private int vramGb;
    private String status;
    private LocalDateTime lastHeartbeat;

    public MachineNode() {
        this.id = UUID.randomUUID().toString();
        this.status = "ONLINE";
        this.lastHeartbeat = LocalDateTime.now();
    }

    public void refreshHeartbeat() {
        this.status = "ONLINE";
        this.lastHeartbeat = LocalDateTime.now();
    }
    
    public void markOffline() {
        this.status = "OFFLINE";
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void setLastHeartbeat(LocalDateTime lastHeartbeat) {
        this.lastHeartbeat = lastHeartbeat;
    }
}