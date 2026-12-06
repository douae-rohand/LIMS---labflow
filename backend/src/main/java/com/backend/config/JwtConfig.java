package com.backend.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Propriétés JWT lues depuis application.yaml / variables d'environnement.
 */
@Getter
@Configuration
public class JwtConfig {

    @Value("${jwt.secret}")
    private String secret;

    /** Durée de validité du token d'accès en millisecondes. */
    @Value("${jwt.expiration}")
    private long expiration;

    /** Durée de validité du refresh token en millisecondes. */
    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    /** Durée de validité du jeton 2FA temporaire en millisecondes (15 min, comme le code e-mail). */
    @Value("${jwt.two-factor-expiration:900000}")
    private long twoFactorExpiration;

    /** Valeur d'exemple de application.yaml : publique, elle permettrait de forger des jetons. */
    static final String SECRET_EXEMPLE = "changeme-at-least-64-chars-base64-encoded-secret-for-HS512-algorithm";

    /** Refuse de démarrer avec le secret d'exemple ou un secret trop court pour HS512 (64 octets). */
    @jakarta.annotation.PostConstruct
    void verifierSecret() {
        if (secret == null || secret.isBlank() || SECRET_EXEMPLE.equals(secret.trim())) {
            throw new IllegalStateException(
                    "JWT_SECRET n'est pas défini : renseignez un secret aléatoire dans backend/.env.");
        }
        if (secret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 64) {
            throw new IllegalStateException("JWT_SECRET est trop court : 64 caractères au minimum (HS512).");
        }
    }
}
