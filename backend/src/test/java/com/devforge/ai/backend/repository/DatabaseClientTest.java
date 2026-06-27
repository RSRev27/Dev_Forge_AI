package com.devforge.ai.backend.repository;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseClientTest {

    @Test
    void blankUrlDisablesDatabase() {
        DatabaseClient client = new DatabaseClient("  ", "user", "password");

        assertFalse(client.isEnabled());
        assertThrows(IllegalStateException.class, client::getConnection);
    }

    @Test
    void nullConfigurationDisablesDatabase() {
        DatabaseClient client = new DatabaseClient(null, null, null);

        assertFalse(client.isEnabled());
        assertThrows(IllegalStateException.class, client::getConnection);
    }

    @Test
    void invalidUrlReportsConnectionFailure() {
        DatabaseClient client = new DatabaseClient("jdbc:not-a-real-driver://localhost", "user", "password");

        assertTrue(client.isEnabled());

        IllegalStateException exception = assertThrows(IllegalStateException.class, client::getConnection);
        assertTrue(exception.getMessage().contains("Could not connect"));
    }
}
