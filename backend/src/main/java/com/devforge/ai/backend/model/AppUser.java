package com.devforge.ai.backend.model;

import java.time.LocalDateTime;

public class AppUser {

    private Long userId;
    private final String username;
    private String passwordHash;
    private UserRole role;
    private final LocalDateTime createdAt;

    public AppUser(String username, String passwordHash, UserRole role) {
        this(null, username, passwordHash, role, LocalDateTime.now());
    }

    public AppUser(
            Long userId,
            String username,
            String passwordHash,
            UserRole role,
            LocalDateTime createdAt
    ) {
        this.userId = userId;
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role == null ? UserRole.VIEWER : role;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
    }

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserRole getRole() {
        return role;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void setRole(UserRole role) {
        this.role = role;
    }
}
