package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.dto.ConversationSummary;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.TaskStatus;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class ConversationDatabaseRepository {

    public record ConversationRow(String id, String title, LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    private final DatabaseClient databaseClient;

    public ConversationDatabaseRepository(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    public boolean isEnabled() {
        return databaseClient.isEnabled();
    }

    public List<ConversationSummary> findAllSummaries() {
        String sql = """
                SELECT c.id, c.title, c.created_at, c.updated_at,
                       COUNT(t.id) AS message_count,
                       MAX(t.created_at) AS last_activity_at
                FROM conversations c
                LEFT JOIN tasks t ON t.conversation_id = c.id
                GROUP BY c.id, c.title, c.created_at, c.updated_at
                ORDER BY COALESCE(MAX(t.created_at), c.created_at) DESC
                """;

        List<ConversationSummary> summaries = new ArrayList<>();

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                summaries.add(new ConversationSummary(
                        resultSet.getString("id"),
                        resultSet.getString("title"),
                        toLocalDateTime(resultSet.getTimestamp("created_at")),
                        toLocalDateTime(resultSet.getTimestamp("updated_at")),
                        resultSet.getInt("message_count"),
                        toLocalDateTime(resultSet.getTimestamp("last_activity_at"))
                ));
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load conversations.", error);
        }

        return summaries;
    }

    public Optional<ConversationRow> findConversationById(String id) {
        String sql = "SELECT id, title, created_at, updated_at FROM conversations WHERE id = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(new ConversationRow(
                            resultSet.getString("id"),
                            resultSet.getString("title"),
                            toLocalDateTime(resultSet.getTimestamp("created_at")),
                            toLocalDateTime(resultSet.getTimestamp("updated_at"))
                    ));
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load conversation.", error);
        }

        return Optional.empty();
    }

    public List<AiTask> findTasksByConversationId(String conversationId) {
        String sql = "SELECT * FROM tasks WHERE conversation_id = ? ORDER BY created_at ASC";
        List<AiTask> tasks = new ArrayList<>();

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, conversationId);

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    tasks.add(mapTask(resultSet));
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load conversation tasks.", error);
        }

        return tasks;
    }

    public boolean renameConversation(String id, String title) {
        String sql = "UPDATE conversations SET title = ? WHERE id = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, title);
            statement.setString(2, id);

            return statement.executeUpdate() > 0;
        } catch (SQLException error) {
            throw new IllegalStateException("Could not rename conversation.", error);
        }
    }

    public boolean deleteConversation(String id) {
        try (Connection connection = databaseClient.getConnection()) {
            connection.setAutoCommit(false);

            try {
                deleteExecutionHistoryForConversation(connection, id);
                deleteTasksForConversation(connection, id);
                boolean deleted = deleteConversationRow(connection, id);

                connection.commit();
                return deleted;
            } catch (SQLException error) {
                connection.rollback();
                throw error;
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not delete conversation.", error);
        }
    }

    private void deleteExecutionHistoryForConversation(Connection connection, String conversationId) throws SQLException {
        String sql = """
                DELETE FROM worker_execution_history
                WHERE task_id IN (SELECT id FROM tasks WHERE conversation_id = ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, conversationId);
            statement.executeUpdate();
        }
    }

    private void deleteTasksForConversation(Connection connection, String conversationId) throws SQLException {
        String sql = "DELETE FROM tasks WHERE conversation_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, conversationId);
            statement.executeUpdate();
        }
    }

    private boolean deleteConversationRow(Connection connection, String conversationId) throws SQLException {
        String sql = "DELETE FROM conversations WHERE id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, conversationId);
            return statement.executeUpdate() > 0;
        }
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

    private LocalDateTime toLocalDateTime(Timestamp value) {
        return value == null ? null : value.toLocalDateTime();
    }
}
