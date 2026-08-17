package com.devforge.ai.backend.security;

import com.devforge.ai.backend.model.AppUser;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

@Service
public class JwtService {

    public static final String ROLE_CLAIM = "role";

    private static final Logger LOGGER = LoggerFactory.getLogger(JwtService.class);
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final Duration tokenLifetime;

    public JwtService(
            @Value("${devforge.security.jwt-secret:}") String configuredSecret,
            @Value("${devforge.security.jwt-expiry-minutes:720}") long expiryMinutes
    ) {
        SecretKeySpec signingKey = new SecretKeySpec(resolveSecretBytes(configuredSecret), HMAC_ALGORITHM);

        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
        this.jwtDecoder = NimbusJwtDecoder.withSecretKey(signingKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        this.tokenLifetime = Duration.ofMinutes(expiryMinutes);
    }

    public JwtDecoder getJwtDecoder() {
        return jwtDecoder;
    }

    public Instant expiryFor(Instant issuedAt) {
        return issuedAt.plus(tokenLifetime);
    }

    public String issueToken(AppUser user) {
        Instant issuedAt = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.getUsername())
                .claim(ROLE_CLAIM, user.getRole().name())
                .issuedAt(issuedAt)
                .expiresAt(expiryFor(issuedAt))
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * HMAC-SHA256 needs exactly 256 bits of key material, but an operator-supplied secret can be
     * any length, so the configured value is hashed down to 32 bytes. When no secret is set a
     * random one is generated: tokens then stop working across restarts, which is inconvenient but
     * far safer than shipping a fixed fallback secret that would let anyone mint an admin token.
     */
    private byte[] resolveSecretBytes(String configuredSecret) {
        String secret = configuredSecret == null ? "" : configuredSecret.trim();

        if (secret.isBlank()) {
            LOGGER.warn(
                    "devforge.security.jwt-secret is not set. Generating a random signing key; "
                            + "issued tokens will be rejected after a backend restart. "
                            + "Set DEVFORGE_JWT_SECRET to a long random value for stable logins."
            );

            byte[] randomSecret = new byte[32];
            new SecureRandom().nextBytes(randomSecret);
            return randomSecret;
        }

        return digest("SHA-256", secret);
    }

    static byte[] digest(String algorithm, String value) {
        try {
            return MessageDigest.getInstance(algorithm).digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(algorithm + " is required to derive the JWT signing key.", error);
        }
    }
}
