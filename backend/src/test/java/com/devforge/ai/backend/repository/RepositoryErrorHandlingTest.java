package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;
import com.devforge.ai.backend.model.WorkerNode;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class RepositoryErrorHandlingTest {

    @Test
    void taskRepositoryWrapsSqlExceptions() throws Exception {
        DatabaseClient databaseClient = failingDatabaseClient();
        TaskDatabaseRepository repository = new TaskDatabaseRepository(databaseClient);
        AiTask task = new AiTask("prompt", "CHAT", null, null, null, "NEW_CHAT");

        assertThrows(IllegalStateException.class, () -> repository.save(task));
        assertThrows(IllegalStateException.class, repository::findAll);
        assertThrows(IllegalStateException.class, () -> repository.findById("task-1"));
    }

    @Test
    void workerRepositoryWrapsSqlExceptions() throws Exception {
        DatabaseClient databaseClient = failingDatabaseClient();
        WorkerDatabaseRepository repository = new WorkerDatabaseRepository(databaseClient);
        WorkerNode worker = new WorkerNode();

        assertThrows(IllegalStateException.class, () -> repository.save(worker));
        assertThrows(IllegalStateException.class, repository::getAllWorkers);
        assertThrows(IllegalStateException.class, () -> repository.findById("worker-1"));
        assertThrows(IllegalStateException.class, () -> repository.deleteById("worker-1"));
        assertThrows(IllegalStateException.class, () -> repository.markInactiveWorkersOffline(java.time.LocalDateTime.now()));
    }

    @Test
    void userRepositoryWrapsSqlExceptions() throws Exception {
        DatabaseClient databaseClient = failingDatabaseClient();
        UserDatabaseRepository repository = new UserDatabaseRepository(databaseClient);
        AppUser user = new AppUser("alice", "hash", UserRole.VIEWER);

        assertTrue(repository.isEnabled());
        assertThrows(IllegalStateException.class, () -> repository.findByUsername("alice"));
        assertThrows(IllegalStateException.class, repository::findAll);
        assertThrows(IllegalStateException.class, () -> repository.create(user));
        assertThrows(IllegalStateException.class, () -> repository.updateRole("alice", UserRole.ADMIN));
        assertThrows(IllegalStateException.class, () -> repository.deleteByUsername("alice"));
    }

    @Test
    void conversationRepositoryWrapsSqlExceptions() throws Exception {
        DatabaseClient databaseClient = failingDatabaseClient();
        ConversationDatabaseRepository repository = new ConversationDatabaseRepository(databaseClient);

        assertTrue(repository.isEnabled());
        assertThrows(IllegalStateException.class, repository::findAllSummaries);
        assertThrows(IllegalStateException.class, () -> repository.findConversationById("conversation-1"));
        assertThrows(IllegalStateException.class, () -> repository.findTasksByConversationId("conversation-1"));
        assertThrows(IllegalStateException.class, () -> repository.renameConversation("conversation-1", "title"));
        assertThrows(IllegalStateException.class, () -> repository.deleteConversation("conversation-1"));
    }

    private DatabaseClient failingDatabaseClient() throws SQLException {
        Connection connection = mock(Connection.class);
        when(connection.prepareStatement(anyString())).thenThrow(new SQLException("database failed"));
        // UserDatabaseRepository.create() asks for generated keys, which is a different overload.
        when(connection.prepareStatement(anyString(), anyInt())).thenThrow(new SQLException("database failed"));

        DatabaseClient databaseClient = mock(DatabaseClient.class);
        when(databaseClient.isEnabled()).thenReturn(true);
        when(databaseClient.getConnection()).thenReturn(connection);

        return databaseClient;
    }
}
