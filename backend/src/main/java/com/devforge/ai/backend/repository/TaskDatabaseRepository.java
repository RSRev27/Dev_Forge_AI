package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.TaskStatus;
import org.springframework.stereotype.Repository;

import java.sql.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class TaskDatabaseRepository {

    private final DatabaseClient databaseClient;

    public TaskDatabaseRepository(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    public boolean isEnabled() {
        return databaseClient.isEnabled();
    }

    public void save(AiTask task) {
        String sql = """
                INSERT INTO tasks (
                    id, conversation_id, prompt, task_type, requested_model, preferred_node_id,
                    conversation_mode, assigned_worker_id, status, result, error_message,
                    created_at, started_at, completed_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    conversation_id = VALUES(conversation_id),
                    prompt = VALUES(prompt),
                    task_type = VALUES(task_type),
                    requested_model = VALUES(requested_model),
                    preferred_node_id = VALUES(preferred_node_id),
                    conversation_mode = VALUES(conversation_mode),
                    assigned_worker_id = VALUES(assigned_worker_id),
                    status = VALUES(status),
                    result = VALUES(result),
                    error_message = VALUES(error_message),
                    created_at = VALUES(created_at),
                    started_at = VALUES(started_at),
                    completed_at = VALUES(completed_at),
                    updated_at = VALUES(updated_at)
                """;

        try (Connection connection = databaseClient.getConnection()) {
            connection.setAutoCommit(false);
            upsertConversation(connection, task);

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bindTask(statement, task);
                statement.executeUpdate();
            }

            recordExecutionHistory(connection, task);
            connection.commit();
        } catch (SQLException error) {
            throw new IllegalStateException("Could not save AI task.", error);
        }
    }

    public List<AiTask> findAll() {
        String sql = "SELECT * FROM tasks ORDER BY created_at DESC";
        List<AiTask> tasks = new ArrayList<>();

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                tasks.add(mapTask(resultSet));
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load AI tasks.", error);
        }

        return tasks;
    }

    public Optional<AiTask> findById(String id) {
        String sql = "SELECT * FROM tasks WHERE id = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapTask(resultSet));
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load AI task.", error);
        }

        return Optional.empty();
    }

    private void upsertConversation(Connection connection, AiTask task) throws SQLException {
        if (task.getConversationId() == null || task.getConversationId().isBlank()) {
            return;
        }

        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT IGNORE INTO conversations (id, title) VALUES (?, ?)"
        )) {
            statement.setString(1, task.getConversationId());
            statement.setString(2, buildConversationTitle(task.getPrompt()));
            statement.executeUpdate();
        }
    }

    private void recordExecutionHistory(Connection connection, AiTask task) throws SQLException {
        if (task.getStatus() != TaskStatus.COMPLETED && task.getStatus() != TaskStatus.FAILED) {
            return;
        }

        String sql = """
                INSERT INTO worker_execution_history (
                    task_id, worker_id, status, started_at, completed_at,
                    duration_ms, result_preview, error_message
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    worker_id = VALUES(worker_id),
                    status = VALUES(status),
                    started_at = VALUES(started_at),
                    completed_at = VALUES(completed_at),
                    duration_ms = VALUES(duration_ms),
                    result_preview = VALUES(result_preview),
                    error_message = VALUES(error_message)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, task.getId());
            statement.setString(2, task.getAssignedWorkerId());
            statement.setString(3, task.getStatus().name());
            statement.setTimestamp(4, toTimestamp(resolveStartedAt(task)));
            statement.setTimestamp(5, toTimestamp(resolveCompletedAt(task)));
            setNullableInteger(statement, 6, computeDurationMs(task));
            statement.setString(7, buildResultPreview(task.getResult()));
            statement.setString(8, task.getErrorMessage());
            statement.executeUpdate();
        }
    }

    private String buildConversationTitle(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return "Untitled conversation";
        }

        String trimmedPrompt = prompt.trim();
        return trimmedPrompt.length() > 120
                ? trimmedPrompt.substring(0, 120)
                : trimmedPrompt;
    }

    private void bindTask(PreparedStatement statement, AiTask task) throws SQLException {
        statement.setString(1, task.getId());
        statement.setString(2, task.getConversationId());
        statement.setString(3, task.getPrompt());
        statement.setString(4, task.getTaskType());
        statement.setString(5, task.getRequestedModel());
        statement.setString(6, task.getPreferredNodeId());
        statement.setString(7, task.getConversationMode());
        statement.setString(8, task.getAssignedWorkerId());
        statement.setString(9, task.getStatus().name());
        statement.setString(10, task.getResult());
        statement.setString(11, task.getErrorMessage());
        statement.setTimestamp(12, toTimestamp(task.getCreatedAt()));
        statement.setTimestamp(13, toTimestamp(task.getStartedAt()));
        statement.setTimestamp(14, toTimestamp(task.getCompletedAt()));
        statement.setTimestamp(15, toTimestamp(task.getUpdatedAt()));
    }

    private AiTask mapTask(ResultSet resultSet) throws SQLException {
        return new AiTask(
                resultSet.getString("id"),
                resultSet.getString("prompt"),
                resultSet.getString("task_type"),
                resultSet.getString("requested_model"),
                resultSet.getString("preferred_node_id"),
                resultSet.getString("conversation_id"),
                resultSet.getString("conversation_mode"),
                resultSet.getString("assigned_worker_id"),
                TaskStatus.valueOf(resultSet.getString("status")),
                resultSet.getString("result"),
                resultSet.getString("error_message"),
                toLocalDateTime(resultSet.getTimestamp("created_at")),
                toLocalDateTime(resultSet.getTimestamp("started_at")),
                toLocalDateTime(resultSet.getTimestamp("completed_at")),
                toLocalDateTime(resultSet.getTimestamp("updated_at"))
        );
    }

    private LocalDateTime resolveStartedAt(AiTask task) {
        if (task.getStartedAt() != null) {
            return task.getStartedAt();
        }

        if (task.getCreatedAt() != null) {
            return task.getCreatedAt();
        }

        return LocalDateTime.now();
    }

    private LocalDateTime resolveCompletedAt(AiTask task) {
        if (task.getCompletedAt() != null) {
            return task.getCompletedAt();
        }

        if (task.getUpdatedAt() != null) {
            return task.getUpdatedAt();
        }

        return LocalDateTime.now();
    }

    private Integer computeDurationMs(AiTask task) {
        LocalDateTime startedAt = resolveStartedAt(task);
        LocalDateTime completedAt = resolveCompletedAt(task);

        if (completedAt.isBefore(startedAt)) {
            return null;
        }

        long durationMs = Duration.between(startedAt, completedAt).toMillis();
        return durationMs > Integer.MAX_VALUE
                ? Integer.MAX_VALUE
                : (int) durationMs;
    }

    private String buildResultPreview(String result) {
        if (result == null || result.isBlank()) {
            return null;
        }

        String normalizedResult = result.trim();
        return normalizedResult.length() > 500
                ? normalizedResult.substring(0, 500)
                : normalizedResult;
    }

    private void setNullableInteger(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
            return;
        }

        statement.setInt(index, value);
    }

    private Timestamp toTimestamp(LocalDateTime value) {
        return value == null ? null : Timestamp.valueOf(value);
    }

    private LocalDateTime toLocalDateTime(Timestamp value) {
        return value == null ? null : value.toLocalDateTime();
    }
}
