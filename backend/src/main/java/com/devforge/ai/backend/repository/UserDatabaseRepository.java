package com.devforge.ai.backend.repository;

import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class UserDatabaseRepository {

    private final DatabaseClient databaseClient;

    public UserDatabaseRepository(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    public boolean isEnabled() {
        return databaseClient.isEnabled();
    }

    public Optional<AppUser> findByUsername(String username) {
        String sql = "SELECT user_id, username, password_hash, role, created_at FROM app_users WHERE username = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapUser(resultSet));
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load user.", error);
        }

        return Optional.empty();
    }

    public List<AppUser> findAll() {
        String sql = "SELECT user_id, username, password_hash, role, created_at FROM app_users ORDER BY username ASC";
        List<AppUser> users = new ArrayList<>();

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                users.add(mapUser(resultSet));
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load users.", error);
        }

        return users;
    }

    public AppUser create(AppUser user) {
        String sql = "INSERT INTO app_users (username, password_hash, role) VALUES (?, ?, ?)";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, user.getUsername());
            statement.setString(2, user.getPasswordHash());
            statement.setString(3, user.getRole().name());
            statement.executeUpdate();

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    user.setUserId(keys.getLong(1));
                }
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not create user.", error);
        }

        return user;
    }

    public boolean updateRole(String username, UserRole role) {
        String sql = "UPDATE app_users SET role = ? WHERE username = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, role.name());
            statement.setString(2, username);

            return statement.executeUpdate() > 0;
        } catch (SQLException error) {
            throw new IllegalStateException("Could not update user role.", error);
        }
    }

    public boolean deleteByUsername(String username) {
        String sql = "DELETE FROM app_users WHERE username = ?";

        try (Connection connection = databaseClient.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);

            return statement.executeUpdate() > 0;
        } catch (SQLException error) {
            throw new IllegalStateException("Could not delete user.", error);
        }
    }

    private AppUser mapUser(ResultSet resultSet) throws SQLException {
        return new AppUser(
                resultSet.getLong("user_id"),
                resultSet.getString("username"),
                resultSet.getString("password_hash"),
                UserRole.fromValue(resultSet.getString("role")),
                toLocalDateTime(resultSet.getTimestamp("created_at"))
        );
    }

    private LocalDateTime toLocalDateTime(Timestamp value) {
        return value == null ? null : value.toLocalDateTime();
    }
}
