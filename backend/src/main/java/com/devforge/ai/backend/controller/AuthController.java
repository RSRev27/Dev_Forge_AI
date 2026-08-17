package com.devforge.ai.backend.controller;

import com.devforge.ai.backend.dto.LoginRequest;
import com.devforge.ai.backend.dto.LoginResponse;
import com.devforge.ai.backend.dto.UserSummary;
import com.devforge.ai.backend.exception.InvalidCredentialsException;
import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.security.JwtService;
import com.devforge.ai.backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;
    private final JwtService jwtService;

    public AuthController(UserService userService, JwtService jwtService) {
        this.userService = userService;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        AppUser user = userService
                .authenticate(request.username(), request.password())
                .orElseThrow(InvalidCredentialsException::new);

        String token = jwtService.issueToken(user);

        return ResponseEntity.ok(new LoginResponse(
                token,
                user.getUsername(),
                user.getRole(),
                jwtService.expiryFor(Instant.now())
        ));
    }

    /**
     * Resolves the caller from the database rather than from the token claims, so a role change
     * takes effect on the next request instead of only after the old token expires.
     */
    @GetMapping("/me")
    public ResponseEntity<UserSummary> currentUser(@AuthenticationPrincipal Jwt jwt) {
        AppUser user = userService
                .findByUsername(jwt.getSubject())
                .orElseThrow(InvalidCredentialsException::new);

        return ResponseEntity.ok(UserSummary.from(user));
    }
}
