package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.TaskStatus;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryIntegrationTest {

    private static final String JDBC_URL = "jdbc:h2:mem:devforge_repository_test;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1";

    private DatabaseClient databaseClient;
    private WorkerDatabaseRepository workerRepository;
    private TaskDatabaseRepository taskRepository;

    @BeforeEach
    void setUp() throws Exception {
        databaseClient = new DatabaseClient(JDBC_URL, "sa", "");
        workerRepository = new WorkerDatabaseRepository(databaseClient);
        taskRepository = new TaskDatabaseRepository(databaseClient);
        resetSchema();
    }

    @Test
    void databaseClientConnectsWhenUrlIsConfigured() throws Exception {
        assertTrue(databaseClient.isEnabled());

        try (Connection connection = databaseClient.getConnection()) {
            assertFalse(connection.isClosed());
        }
    }

    @Test
    void workerRepositoryPersistsModelsDeletesAndMarksInactiveWorkers() {
        WorkerNode worker = worker("worker-1", "repo-worker");
        worker.setSupportedModels(List.of("llama3.2", "tinyllama"));
        workerRepository.save(worker);

        WorkerNode loadedWorker = workerRepository.findById("worker-1").orElseThrow();

        assertEquals("repo-worker", loadedWorker.getName());
        assertEquals(List.of("llama3.2", "tinyllama"), loadedWorker.getSupportedModels());
        assertEquals(List.of("worker-1"), workerRepository.getAllWorkers().stream().map(WorkerNode::getId).toList());
        assertTrue(workerRepository.findById("missing").isEmpty());

        assertTrue(workerRepository.markInactiveWorkersOffline(LocalDateTime.now().minusSeconds(30)).isEmpty());

        loadedWorker.setCurrentLoad(1);
        loadedWorker.setLastHeartbeat(LocalDateTime.now().minusMinutes(5));
        workerRepository.save(loadedWorker);

        List<String> offlineWorkers = workerRepository.markInactiveWorkersOffline(LocalDateTime.now().minusSeconds(60));

        assertEquals(List.of("worker-1"), offlineWorkers);
        assertEquals(WorkerStatus.OFFLINE, workerRepository.findById("worker-1").orElseThrow().getStatus());
        assertTrue(workerRepository.deleteById("worker-1"));
        assertFalse(workerRepository.deleteById("worker-1"));
    }

    @Test
    void workerRepositoryHandlesNullTimestamps() {
        WorkerNode worker = worker("worker-null-time", "repo-worker-null-time");
        worker.setRegisteredAt(null);
        worker.setLastHeartbeat(null);

        workerRepository.save(worker);

        WorkerNode loadedWorker = workerRepository.findById("worker-null-time").orElseThrow();

        assertNull(loadedWorker.getRegisteredAt());
        assertNull(loadedWorker.getLastHeartbeat());
    }

    @Test
    void taskRepositoryPersistsTasksAndExecutionHistory() throws Exception {
        WorkerNode worker = worker("worker-1", "repo-worker");
        workerRepository.save(worker);

        AiTask queuedTask = new AiTask(
                "task-queued",
                "Explain DevForge AI",
                "CHAT",
                "llama3.2",
                null,
                null,
                null,
                null,
                TaskStatus.QUEUED,
                null,
                null,
                LocalDateTime.now().minusMinutes(3),
                null,
                null,
                LocalDateTime.now().minusMinutes(3)
        );
        taskRepository.save(queuedTask);

        assertEquals("Explain DevForge AI", taskRepository.findById("task-queued").orElseThrow().getPrompt());
        assertTrue(taskRepository.findById("missing").isEmpty());

        String longPrompt = "x".repeat(130);
        String longResult = "result ".repeat(100);
        AiTask completedTask = new AiTask(
                "task-completed",
                longPrompt,
                "CHAT",
                "llama3.2",
                null,
                "conversation-1",
                "NEW_CHAT",
                "worker-1",
                TaskStatus.COMPLETED,
                longResult,
                null,
                LocalDateTime.now().minusMinutes(2),
                LocalDateTime.now().minusSeconds(90),
                LocalDateTime.now().minusSeconds(30),
                LocalDateTime.now().minusSeconds(30)
        );
        taskRepository.save(completedTask);

        AiTask failedTask = new AiTask(
                "task-failed",
                "Broken model",
                "CHAT",
                "llama3.2",
                null,
                "conversation-2",
                "NEW_CHAT",
                "worker-1",
                TaskStatus.FAILED,
                null,
                "boom",
                LocalDateTime.now().minusMinutes(2),
                LocalDateTime.now(),
                LocalDateTime.now().minusSeconds(5),
                LocalDateTime.now().minusSeconds(5)
        );
        taskRepository.save(failedTask);

        List<AiTask> tasks = taskRepository.findAll();

        assertEquals(3, tasks.size());
        assertEquals(TaskStatus.COMPLETED, taskRepository.findById("task-completed").orElseThrow().getStatus());

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT c.title, h.duration_ms, h.result_preview, h.error_message " +
                             "FROM conversations c " +
                             "LEFT JOIN worker_execution_history h ON h.task_id = 'task-completed' " +
                             "WHERE c.id = 'conversation-1'"
             )) {
            assertTrue(resultSet.next());
            assertEquals(120, resultSet.getString("title").length());
            assertEquals(500, resultSet.getString("result_preview").length());
            assertNotNull(resultSet.getInt("duration_ms"));
            assertNull(resultSet.getString("error_message"));
        }

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT duration_ms, error_message FROM worker_execution_history WHERE task_id = 'task-failed'"
             )) {
            assertTrue(resultSet.next());
            assertEquals(0, resultSet.getInt("duration_ms"));
            assertTrue(resultSet.wasNull());
            assertEquals("boom", resultSet.getString("error_message"));
        }
    }

    @Test
    void taskRepositoryHandlesFallbackDatesTitlesAndPreviewVariants() throws Exception {
        WorkerNode worker = worker("worker-1", "repo-worker");
        workerRepository.save(worker);

        AiTask blankConversationTask = new AiTask(
                "task-blank-conversation",
                "   ",
                "CHAT",
                null,
                null,
                "conversation-blank",
                "NEW_CHAT",
                "worker-1",
                TaskStatus.COMPLETED,
                "short result",
                null,
                LocalDateTime.now(),
                null,
                null,
                LocalDateTime.now()
        );
        taskRepository.save(blankConversationTask);

        AiTask hugeDurationTask = new AiTask(
                "task-huge-duration",
                "Long running task",
                "CHAT",
                null,
                null,
                "conversation-huge",
                "NEW_CHAT",
                "worker-1",
                TaskStatus.COMPLETED,
                "small result",
                null,
                LocalDateTime.of(1900, 1, 1, 0, 0),
                LocalDateTime.of(1900, 1, 1, 0, 0),
                LocalDateTime.of(2100, 1, 1, 0, 0),
                LocalDateTime.of(2100, 1, 1, 0, 0)
        );
        taskRepository.save(hugeDurationTask);

        AiTask fallbackDateTask = new AiTask(
                "task-fallback-dates",
                "Fallback dates",
                "CHAT",
                null,
                null,
                "conversation-fallback",
                "NEW_CHAT",
                "worker-1",
                TaskStatus.COMPLETED,
                "fallback result",
                null,
                LocalDateTime.now(),
                null,
                null,
                LocalDateTime.now()
        );
        setField(fallbackDateTask, "createdAt", null);
        setField(fallbackDateTask, "updatedAt", null);
        taskRepository.save(fallbackDateTask);

        AiTask blankResultTask = new AiTask(
                "task-blank-result",
                "Blank result",
                "CHAT",
                null,
                null,
                "conversation-blank-result",
                "NEW_CHAT",
                "worker-1",
                TaskStatus.COMPLETED,
                "   ",
                null,
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        taskRepository.save(blankResultTask);

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT c.title, h.result_preview " +
                             "FROM conversations c " +
                             "JOIN worker_execution_history h ON h.task_id = 'task-blank-conversation' " +
                             "WHERE c.id = 'conversation-blank'"
             )) {
            assertTrue(resultSet.next());
            assertEquals("Untitled conversation", resultSet.getString("title"));
            assertEquals("short result", resultSet.getString("result_preview"));
        }

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT duration_ms FROM worker_execution_history WHERE task_id = 'task-huge-duration'"
             )) {
            assertTrue(resultSet.next());
            assertEquals(Integer.MAX_VALUE, resultSet.getInt("duration_ms"));
        }

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT started_at, completed_at FROM worker_execution_history WHERE task_id = 'task-fallback-dates'"
             )) {
            assertTrue(resultSet.next());
            assertNotNull(resultSet.getTimestamp("started_at"));
            assertNotNull(resultSet.getTimestamp("completed_at"));
        }

        try (Connection connection = databaseClient.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT result_preview FROM worker_execution_history WHERE task_id = 'task-blank-result'"
             )) {
            assertTrue(resultSet.next());
            assertNull(resultSet.getString("result_preview"));
        }
    }

    private WorkerNode worker(String id, String name) {
        WorkerNode worker = new WorkerNode();
        worker.setId(id);
        worker.setName(name);
        worker.setHost("localhost");
        worker.setPort(8001);
        worker.setCpuCores(4);
        worker.setRamGb(16);
        worker.setGpu("NONE");
        worker.setVramGb(0);
        worker.setCurrentLoad(0);
        worker.setMaxConcurrentTasks(2);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setRegisteredAt(LocalDateTime.now().minusMinutes(10));
        worker.setLastHeartbeat(LocalDateTime.now());
        worker.setSupportedModels(List.of("llama3.2"));
        return worker;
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
                    CREATE TABLE worker_supported_models (
                        worker_id varchar(36) NOT NULL,
                        model_name varchar(100) NOT NULL,
                        PRIMARY KEY (worker_id, model_name)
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

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
