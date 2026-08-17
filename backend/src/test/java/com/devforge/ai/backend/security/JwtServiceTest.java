package com.devforge.ai.backend.security;

import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String SECRET = "a-long-enough-test-signing-secret-value";

    @Test
    void issuedTokenCarriesSubjectRoleAndExpiry() {
        JwtService jwtService = new JwtService(SECRET, 60);
        AppUser user = new AppUser("alice", "hash", UserRole.OPERATOR);

        String token = jwtService.issueToken(user);
        Jwt decoded = jwtService.getJwtDecoder().decode(token);

        assertEquals("alice", decoded.getSubject());
        assertEquals("OPERATOR", decoded.getClaimAsString(JwtService.ROLE_CLAIM));
        assertNotNull(decoded.getExpiresAt());
        assertTrue(decoded.getExpiresAt().isAfter(Instant.now()));
    }

    @Test
    void expiryHonoursTheConfiguredLifetime() {
        JwtService jwtService = new JwtService(SECRET, 30);
        Instant issuedAt = Instant.parse("2026-01-01T00:00:00Z");

        assertEquals(Instant.parse("2026-01-01T00:30:00Z"), jwtService.expiryFor(issuedAt));
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService jwtService = new JwtService(SECRET, 60);
        String token = jwtService.issueToken(new AppUser("alice", "hash", UserRole.VIEWER));
        String tampered = token.substring(0, token.length() - 3) + "aaa";

        assertThrows(JwtException.class, () -> jwtService.getJwtDecoder().decode(tampered));
    }

    @Test
    void aTokenSignedWithADifferentSecretIsRejected() {
        JwtService issuer = new JwtService(SECRET, 60);
        JwtService otherDeployment = new JwtService("a-completely-different-signing-secret", 60);

        String token = issuer.issueToken(new AppUser("alice", "hash", UserRole.ADMIN));

        assertThrows(JwtException.class, () -> otherDeployment.getJwtDecoder().decode(token));
    }

    @Test
    void aBlankSecretFallsBackToAGeneratedKeyRatherThanAKnownDefault() {
        JwtService first = new JwtService("  ", 60);
        JwtService second = new JwtService(null, 60);

        String token = first.issueToken(new AppUser("alice", "hash", UserRole.VIEWER));

        assertEquals("alice", first.getJwtDecoder().decode(token).getSubject());
        // Two instances generate independent random keys, so tokens are not portable between them.
        assertThrows(JwtException.class, () -> second.getJwtDecoder().decode(token));
    }

    @Test
    void aShortSecretIsAcceptedBecauseItIsHashedToTheRequiredKeyLength() {
        JwtService jwtService = new JwtService("short", 60);

        String token = jwtService.issueToken(new AppUser("alice", "hash", UserRole.ADMIN));

        assertEquals("alice", jwtService.getJwtDecoder().decode(token).getSubject());
    }

    @Test
    void anUnavailableDigestAlgorithmSurfacesAsAConfigurationFailure() {
        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> JwtService.digest("NoSuchAlgorithm-256", "secret")
        );

        assertTrue(error.getMessage().contains("NoSuchAlgorithm-256"));
    }
}
