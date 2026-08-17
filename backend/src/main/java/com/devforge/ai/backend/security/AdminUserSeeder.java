package com.devforge.ai.backend.security;

import com.devforge.ai.backend.model.UserRole;
import com.devforge.ai.backend.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the bootstrap administrator from configuration at startup.
 *
 * <p>There is deliberately no default password. If {@code DEVFORGE_ADMIN_PASSWORD} is unset no
 * account is created at all, because a well-known default admin password is worse than having no
 * admin: it is the first thing an attacker tries.
 */
@Component
public class AdminUserSeeder implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminUserSeeder.class);

    private final UserService userService;
    private final String adminUsername;
    private final String adminPassword;

    public AdminUserSeeder(
            UserService userService,
            @Value("${devforge.security.admin-username:admin}") String adminUsername,
            @Value("${devforge.security.admin-password:}") String adminPassword
    ) {
        this.userService = userService;
        this.adminUsername = adminUsername == null ? "" : adminUsername.trim();
        this.adminPassword = adminPassword == null ? "" : adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedAdminUser();
    }

    public void seedAdminUser() {
        if (adminUsername.isBlank() || adminPassword.isBlank()) {
            LOGGER.warn(
                    "No bootstrap administrator created because DEVFORGE_ADMIN_USERNAME or "
                            + "DEVFORGE_ADMIN_PASSWORD is not set. Set both in .env and restart to log in."
            );
            return;
        }

        if (userService.findByUsername(adminUsername).isPresent()) {
            LOGGER.info("Administrator '{}' already exists; leaving it unchanged.", adminUsername);
            return;
        }

        userService.createUser(adminUsername, adminPassword, UserRole.ADMIN);
        LOGGER.info("Created bootstrap administrator '{}'.", adminUsername);
    }
}
