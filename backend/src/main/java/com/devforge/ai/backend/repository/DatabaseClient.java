package com.devforge.ai.backend.repository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

@Component
public class DatabaseClient {

    private final String url;
    private final String username;
    private final String password;

    public DatabaseClient(
            @Value("${spring.datasource.url:}") String url,
            @Value("${spring.datasource.username:}") String username,
            @Value("${spring.datasource.password:}") String password
    ) {
        this.url = url == null ? "" : url.trim();
        this.username = username == null ? "" : username;
        this.password = password == null ? "" : password;
    }

    public boolean isEnabled() {
        return !url.isBlank();
    }

    public Connection getConnection() {
        if (!isEnabled()) {
            throw new IllegalStateException("Database is not configured.");
        }

        try {
            return DriverManager.getConnection(url, username, password);
        } catch (SQLException error) {
            throw new IllegalStateException("Could not connect to DevForge AI database.", error);
        }
    }
}
