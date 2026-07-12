package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.dto.ConversationSummary;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.TaskStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ConversationDatabaseRepositoryTest {

    private static final String JDBC_URL =
            "jdbc:h2:mem:devforge_conversation_repository_test;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1";

    private DatabaseClient databaseClient;
    private TaskDatabaseRepository taskRepository;
    private ConversationDatabaseRepository conversationRepository;

    @BeforeEach
    void setUp() throws Exception {
        databaseClient = new DatabaseClient(JDBC_URL, "sa", "");
        taskRepository = new TaskDatabaseRepository(databaseClient);
        conversationRepository = new ConversationDatabaseRepository(databaseClient);
        resetSchema();
    }

    @Test
    void findAllSummariesOrdersByLastActivityAndCountsMessages() {
        taskRepository.save(task("task-1", "conversation-older", "older prompt", TaskStatus.COMPLETED,
                LocalDateTime.now().minusMinutes(10)));
        taskRepository.save(task("task-2", "conversation-newer", "newer prompt", TaskStatus.COMPLETED,
                LocalDateTime.now().minusMinutes(1)));
        taskRepository.save(task("task-3", "conversation-newer", "newer follow up", TaskStatus.COMPLETED,
                LocalDateTime.now()));

        List<ConversationSummary> summaries = conversationRepository.findAllSummaries();

        assertEquals(2, summaries.size());
        assertEquals("conversation-newer", summaries.get(0).id());
        assertEquals(2, summaries.get(0).messageCount());
        assertEquals("conversation-older", summaries.get(1).id());
        assertEquals(1, summaries.get(1).messageCount());
    }

    @Test
    void findAllSummariesHandlesOrphanConversationWithNoTasksAndNullColumns() throws Exception {
        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(
                    "INSERT INTO conversations (id, title, created_at, updated_at) " +
                            "VALUES ('conversation-orphan', NULL, NULL, NULL)"
            );
        }

        List<ConversationSummary> summaries = conversationRepository.findAllSummaries();

        assertEquals(1, summaries.size());
        ConversationSummary summary = summaries.get(0);
        assertEquals("conversation-orphan", summary.id());
        assertNull(summary.title());
        assertNull(summary.createdAt());
        assertNull(summary.lastActivityAt());
        assertEquals(0, summary.messageCount());

        Optional<ConversationDatabaseRepository.ConversationRow> row =
                conversationRepository.findConversationById("conversation-orphan");
        assertNull(row.orElseThrow().createdAt());
        assertNull(row.orElseThrow().updatedAt());
    }

    @Test
    void findConversationByIdReturnsEmptyWhenMissing() {
        Optional<ConversationDatabaseRepository.ConversationRow> row =
                conversationRepository.findConversationById("missing");

        assertTrue(row.isEmpty());
    }

    @Test
    void findTasksByConversationIdReturnsOldestFirst() {
        taskRepository.save(task("task-1", "conversation-1", "first", TaskStatus.COMPLETED,
                LocalDateTime.now().minusMinutes(5)));
        taskRepository.save(task("task-2", "conversation-1", "second", TaskStatus.COMPLETED,
                LocalDateTime.now()));

        List<AiTask> tasks = conversationRepository.findTasksByConversationId("conversation-1");

        assertEquals(2, tasks.size());
        assertEquals("task-1", tasks.get(0).getId());
        assertEquals("task-2", tasks.get(1).getId());
    }

    @Test
    void findTasksByConversationIdHandlesUnstartedTaskWithNullTimestamps() {
        AiTask queuedTask = new AiTask(
                "task-queued", "prompt", "CHAT", "llama3.2", null, "conversation-queued", "NEW_CHAT",
                null, TaskStatus.QUEUED, null, null,
                LocalDateTime.now(), null, null, LocalDateTime.now()
        );
        taskRepository.save(queuedTask);

        List<AiTask> tasks = conversationRepository.findTasksByConversationId("conversation-queued");

        assertEquals(1, tasks.size());
        assertNull(tasks.get(0).getStartedAt());
        assertNull(tasks.get(0).getCompletedAt());
    }

    @Test
    void renameConversationUpdatesTitleAndReturnsFalseWhenMissing() {
        taskRepository.save(task("task-1", "conversation-1", "prompt", TaskStatus.COMPLETED, LocalDateTime.now()));

        assertTrue(conversationRepository.renameConversation("conversation-1", "Renamed title"));
        assertFalse(conversationRepository.renameConversation("missing", "Renamed title"));

        Optional<ConversationDatabaseRepository.ConversationRow> row =
                conversationRepository.findConversationById("conversation-1");
        assertEquals("Renamed title", row.orElseThrow().title());
    }

    @Test
    void deleteConversationRemovesTasksAndExecutionHistory() throws Exception {
        taskRepository.save(task("task-1", "conversation-1", "prompt", TaskStatus.COMPLETED, LocalDateTime.now()));

        assertTrue(conversationRepository.deleteConversation("conversation-1"));
        assertFalse(conversationRepository.deleteConversation("conversation-1"));

        assertTrue(conversationRepository.findTasksByConversationId("conversation-1").isEmpty());
        assertTrue(conversationRepository.findConversationById("conversation-1").isEmpty());

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT COUNT(*) AS total FROM worker_execution_history WHERE task_id = 'task-1'"
             )) {
            assertTrue(resultSet.next());
            assertEquals(0, resultSet.getInt("total"));
        }
    }

    private AiTask task(String id, String conversationId, String prompt, TaskStatus status, LocalDateTime createdAt) {
        return new AiTask(
                id,
                prompt,
                "CHAT",
                "llama3.2",
                null,
                conversationId,
                "NEW_CHAT",
                null,
                status,
                "result",
                null,
                createdAt,
                createdAt,
                createdAt,
                createdAt
        );
    }

    private void resetSchema() throws Exception {
        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS worker_execution_history");
            statement.execute("DROP TABLE IF EXISTS tasks");
            statement.execute("DROP TABLE IF EXISTS worker_supported_models");
            statement.execute("DROP TABLE IF EXISTS workers");
            statement.execute("DROP TABLE IF EXISTS conversations");

            statement.execute("""
                    CREATE TABLE conversations (
                        id varchar(36) PRIMARY KEY,
                        title varchar(255),
                        created_at timestamp DEFAULT CURRENT_TIMESTAMP,
                        updated_at timestamp DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            statement.execute("""
                    CREATE TABLE workers (
                        id varchar(36) PRIMARY KEY,
                        name varchar(100) NOT NULL,
                        host varchar(255) NOT NULL,
                        port int NOT NULL,
                        cpu_cores int NOT NULL,
                        ram_gb int NOT NULL,
                        gpu varchar(100),
                        vram_gb int NOT NULL,
                        current_load int NOT NULL,
                        max_concurrent_tasks int NOT NULL,
                        status varchar(20) NOT NULL,
                        registered_at timestamp,
                        last_heartbeat timestamp
                    )
                    """);
            statement.execute("""
                    CREATE TABLE tasks (
                        id varchar(36) PRIMARY KEY,
                        conversation_id varchar(36),
                        prompt clob NOT NULL,
                        task_type varchar(50) NOT NULL,
                        requested_model varchar(100),
                        preferred_node_id varchar(36),
                        conversation_mode varchar(20) NOT NULL,
                        assigned_worker_id varchar(36),
                        status varchar(20) NOT NULL,
                        result clob,
                        error_message clob,
                        created_at timestamp,
                        started_at timestamp,
                        completed_at timestamp,
                        updated_at timestamp
                    )
                    """);
            statement.execute("""
                    CREATE TABLE worker_execution_history (
                        id bigint AUTO_INCREMENT PRIMARY KEY,
                        task_id varchar(36) UNIQUE,
                        worker_id varchar(36),
                        status varchar(20) NOT NULL,
                        started_at timestamp NOT NULL,
                        completed_at timestamp,
                        duration_ms int,
                        result_preview varchar(500),
                        error_message clob
                    )
                    """);
        }
    }
}
