package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.CreateUserRequest;
import com.devforge.ai.backend.dto.UpdateUserRoleRequest;
import com.devforge.ai.backend.dto.UserSummary;
import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;
import com.devforge.ai.backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Administrator-only user management. Access is enforced centrally by the {@code hasRole("ADMIN")}
 * rule for {@code /api/users/**} in {@link com.devforge.ai.backend.config.SecurityConfig}.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ResponseEntity<List<UserSummary>> listUsers() {
        return ResponseEntity.ok(userService.listUsers().stream().map(UserSummary::from).toList());
    }

    @PostMapping
    public ResponseEntity<UserSummary> createUser(@Valid @RequestBody CreateUserRequest request) {
        AppUser user = userService.createUser(
                request.username(),
                request.password(),
                UserRole.fromValue(request.role())
        );

        return ResponseEntity
                .created(URI.create("/api/users/" + user.getUsername()))
                .body(UserSummary.from(user));
    }

    @PatchMapping("/{username}/role")
    public ResponseEntity<UserSummary> updateRole(
            @PathVariable String username,
            @Valid @RequestBody UpdateUserRoleRequest request
    ) {
        AppUser user = userService.updateRole(username, UserRole.fromValue(request.role()));

        return ResponseEntity.ok(UserSummary.from(user));
    }

    @DeleteMapping("/{username}")
    public ResponseEntity<Void> deleteUser(@PathVariable String username) {
        userService.deleteUser(username);

        return ResponseEntity.noContent().build();
    }
}
