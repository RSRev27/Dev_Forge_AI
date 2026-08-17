package com.devforge.ai.backend.model;

import com.devforge.ai.backend.dto.UserSummary;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class UserModelTest {

    @Test
    void roleParsingIsCaseInsensitiveAndDefaultsToTheLeastPrivilegedRole() {
        assertEquals(UserRole.ADMIN, UserRole.fromValue("admin"));
        assertEquals(UserRole.OPERATOR, UserRole.fromValue("  Operator  "));
        assertEquals(UserRole.VIEWER, UserRole.fromValue("VIEWER"));

        // Anything unrecognised falls back to VIEWER rather than granting extra access.
        assertEquals(UserRole.VIEWER, UserRole.fromValue("superuser"));
        assertEquals(UserRole.VIEWER, UserRole.fromValue(""));
        assertEquals(UserRole.VIEWER, UserRole.fromValue(null));
    }

    @Test
    void roleExposesTheSpringSecurityAuthorityName() {
        assertEquals("ROLE_ADMIN", UserRole.ADMIN.authority());
        assertEquals("ROLE_VIEWER", UserRole.VIEWER.authority());
    }

    @Test
    void appUserDefaultsNullRoleAndCreatedAt() {
        AppUser user = new AppUser(null, "alice", "hash", null, null);

        assertEquals(UserRole.VIEWER, user.getRole());
        assertNotNull(user.getCreatedAt());
        assertNull(user.getUserId());
    }

    @Test
    void appUserSettersUpdateMutableState() {
        AppUser user = new AppUser("alice", "hash", UserRole.VIEWER);

        user.setUserId(7L);
        user.setRole(UserRole.ADMIN);
        user.setPasswordHash("new-hash");

        assertEquals(7L, user.getUserId());
        assertEquals(UserRole.ADMIN, user.getRole());
        assertEquals("new-hash", user.getPasswordHash());
        assertEquals("alice", user.getUsername());
    }

    @Test
    void userSummaryOmitsThePasswordHash() {
        LocalDateTime createdAt = LocalDateTime.now();
        AppUser user = new AppUser(3L, "alice", "very-secret-hash", UserRole.OPERATOR, createdAt);

        UserSummary summary = UserSummary.from(user);

        assertEquals("alice", summary.username());
        assertEquals(UserRole.OPERATOR, summary.role());
        assertEquals(createdAt, summary.createdAt());
        assertFalse(summary.toString().contains("very-secret-hash"));
    }
}
