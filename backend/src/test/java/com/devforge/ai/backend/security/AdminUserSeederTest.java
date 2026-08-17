package com.devforge.ai.backend.security;

import com.devforge.ai.backend.model.UserRole;
import com.devforge.ai.backend.repository.UserDatabaseRepository;
import com.devforge.ai.backend.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminUserSeederTest {

    private UserService userService;

    @BeforeEach
    void setUp() {
        UserDatabaseRepository repository = mock(UserDatabaseRepository.class);
        when(repository.isEnabled()).thenReturn(false);

        userService = new UserService(repository, new BCryptPasswordEncoder());
    }

    @Test
    void seedsTheAdministratorWhenCredentialsAreConfigured() {
        new AdminUserSeeder(userService, "root", "root-password").run(null);

        assertEquals(UserRole.ADMIN, userService.findByUsername("root").orElseThrow().getRole());
    }

    @Test
    void runningTwiceLeavesTheExistingAdministratorUntouched() {
        AdminUserSeeder seeder = new AdminUserSeeder(userService, "root", "root-password");

        seeder.run(null);
        String originalHash = userService.findByUsername("root").orElseThrow().getPasswordHash();
        seeder.run(null);

        assertEquals(1, userService.listUsers().size());
        assertEquals(originalHash, userService.findByUsername("root").orElseThrow().getPasswordHash());
    }

    @Test
    void createsNothingWhenThePasswordIsMissing() {
        new AdminUserSeeder(userService, "root", "   ").run(null);
        new AdminUserSeeder(userService, "root", null).run(null);

        assertTrue(userService.listUsers().isEmpty());
    }

    @Test
    void createsNothingWhenTheUsernameIsMissing() {
        new AdminUserSeeder(userService, "  ", "root-password").run(null);
        new AdminUserSeeder(userService, null, "root-password").run(null);

        assertTrue(userService.listUsers().isEmpty());
    }
}
