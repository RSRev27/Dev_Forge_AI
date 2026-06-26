package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.model.WorkerStatus;
import org.springframework.stereotype.Repository;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class WorkerDatabaseRepository {

    private final DatabaseClient databaseClient;

    public WorkerDatabaseRepository(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    public boolean isEnabled() {
        return databaseClient.isEnabled();
    }

    public void save(WorkerNode worker) {
        String sql = """
                INSERT INTO workers (
                    id, name, host, port, cpu_cores, ram_gb, gpu, vram_gb,
                    current_load, max_concurrent_tasks, status, registered_at, last_heartbeat
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    name = VALUES(name),
                    host = VALUES(host),
                    port = VALUES(port),
                    cpu_cores = VALUES(cpu_cores),
                    ram_gb = VALUES(ram_gb),
                    gpu = VALUES(gpu),
                    vram_gb = VALUES(vram_gb),
                    current_load = VALUES(current_load),
                    max_concurrent_tasks = VALUES(max_concurrent_tasks),
                    status = VALUES(status),
                    registered_at = VALUES(registered_at),
                    last_heartbeat = VALUES(last_heartbeat)
                """;

        try (Connection connection = databaseClient.getConnection()) {
            connection.setAutoCommit(false);

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bindWorker(statement, worker);
                statement.executeUpdate();
            }

            replaceSupportedModels(connection, worker);
            connection.commit();
        } catch (SQLException error) {
            throw new IllegalStateException("Could not save worker node.", error);
        }
    }

    public List<WorkerNode> getAllWorkers() {
        String sql = "SELECT * FROM workers ORDER BY registered_at DESC";
        List<WorkerNode> workers = new ArrayList<>();

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                workers.add(mapWorker(connection, resultSet));
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load workers.", error);
        }

        return workers;
    }

    public Optional<WorkerNode> findById(String id) {
        String sql = "SELECT * FROM workers WHERE id = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapWorker(connection, resultSet));
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load worker.", error);
        }

        return Optional.empty();
    }

    public boolean deleteById(String id) {
        String sql = "DELETE FROM workers WHERE id = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException error) {
            throw new IllegalStateException("Could not delete worker.", error);
        }
    }

    public List<String> markInactiveWorkersOffline(LocalDateTime cutoffTime) {
        String selectSql = """
                SELECT id
                FROM workers
                WHERE last_heartbeat IS NOT NULL
                  AND last_heartbeat < ?
                  AND status <> 'OFFLINE'
                """;
        String updateSql = """
                UPDATE workers
                SET status = 'OFFLINE'
                WHERE last_heartbeat IS NOT NULL
                  AND last_heartbeat < ?
                  AND status <> 'OFFLINE'
                """;
        List<String> workerIds = new ArrayList<>();

        try (Connection connection = databaseClient.getConnection()) {
            try (PreparedStatement selectStatement = connection.prepareStatement(selectSql)) {
                selectStatement.setTimestamp(1, toTimestamp(cutoffTime));

                try (ResultSet resultSet = selectStatement.executeQuery()) {
                    while (resultSet.next()) {
                        workerIds.add(resultSet.getString("id"));
                    }
                }
            }

            if (!workerIds.isEmpty()) {
                try (PreparedStatement updateStatement = connection.prepareStatement(updateSql)) {
                    updateStatement.setTimestamp(1, toTimestamp(cutoffTime));
                    updateStatement.executeUpdate();
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not mark inactive workers offline.", error);
        }

        return workerIds;
    }

    private void bindWorker(PreparedStatement statement, WorkerNode worker) throws SQLException {
        statement.setString(1, worker.getId());
        statement.setString(2, worker.getName());
        statement.setString(3, worker.getHost());
        statement.setInt(4, worker.getPort());
        statement.setInt(5, worker.getCpuCores());
        statement.setInt(6, worker.getRamGb());
        statement.setString(7, worker.getGpu());
        statement.setInt(8, worker.getVramGb());
        statement.setInt(9, worker.getCurrentLoad());
        statement.setInt(10, worker.getMaxConcurrentTasks());
        statement.setString(11, worker.getStatus().name());
        statement.setTimestamp(12, toTimestamp(worker.getRegisteredAt()));
        statement.setTimestamp(13, toTimestamp(worker.getLastHeartbeat()));
    }

    private void replaceSupportedModels(Connection connection, WorkerNode worker) throws SQLException {
        try (PreparedStatement deleteStatement = connection.prepareStatement(
                "DELETE FROM worker_supported_models WHERE worker_id = ?"
        )) {
            deleteStatement.setString(1, worker.getId());
            deleteStatement.executeUpdate();
        }

        try (PreparedStatement insertStatement = connection.prepareStatement(
                "INSERT INTO worker_supported_models (worker_id, model_name) VALUES (?, ?)"
        )) {
            for (String model : worker.getSupportedModels()) {
                insertStatement.setString(1, worker.getId());
                insertStatement.setString(2, model);
                insertStatement.addBatch();
            }

            insertStatement.executeBatch();
        }
    }

    private WorkerNode mapWorker(Connection connection, ResultSet resultSet) throws SQLException {
        WorkerNode worker = new WorkerNode();

        worker.setId(resultSet.getString("id"));
        worker.setName(resultSet.getString("name"));
        worker.setHost(resultSet.getString("host"));
        worker.setPort(resultSet.getInt("port"));
        worker.setCpuCores(resultSet.getInt("cpu_cores"));
        worker.setRamGb(resultSet.getInt("ram_gb"));
        worker.setGpu(resultSet.getString("gpu"));
        worker.setVramGb(resultSet.getInt("vram_gb"));
        worker.setMaxConcurrentTasks(resultSet.getInt("max_concurrent_tasks"));
        worker.setStatus(WorkerStatus.valueOf(resultSet.getString("status")));
        worker.setCurrentLoad(resultSet.getInt("current_load"));
        worker.setRegisteredAt(toLocalDateTime(resultSet.getTimestamp("registered_at")));
        worker.setLastHeartbeat(toLocalDateTime(resultSet.getTimestamp("last_heartbeat")));
        worker.setSupportedModels(loadSupportedModels(connection, worker.getId()));

        return worker;
    }

    private List<String> loadSupportedModels(Connection connection, String workerId) throws SQLException {
        List<String> models = new ArrayList<>();

        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT model_name FROM worker_supported_models WHERE worker_id = ? ORDER BY model_name"
        )) {
            statement.setString(1, workerId);

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    models.add(resultSet.getString("model_name"));
                }
            }
        }

        return models;
    }

    private Timestamp toTimestamp(LocalDateTime value) {
        return value == null ? null : Timestamp.valueOf(value);
    }

    private LocalDateTime toLocalDateTime(Timestamp value) {
        return value == null ? null : value.toLocalDateTime();
    }
}
