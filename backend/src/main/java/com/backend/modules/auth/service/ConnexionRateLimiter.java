package com.backend.modules.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite les échecs de connexion (POST /api/auth/login) pour freiner la recherche de mots de passe.
 *
 * <p>Seuls les échecs sont comptés, par e-mail ({@code max-echecs-par-email}) et par adresse IP
 * ({@code max-echecs-par-ip}), sur une fenêtre de {@code fenetre-secondes}. Une connexion réussie
 * efface le compteur de l'e-mail. Le blocage s'applique que le compte existe ou non : la réponse
 * 429 ne révèle donc pas l'existence d'un compte.
 */
@Slf4j
@Component
public class ConnexionRateLimiter {

    @Value("${app.connexion.rate-limit.max-echecs-par-email:5}")
    private int maxParEmail;

    @Value("${app.connexion.rate-limit.max-echecs-par-ip:20}")
    private int maxParIp;

    @Value("${app.connexion.rate-limit.fenetre-secondes:900}")
    private int fenetreSecondes;

    @Value("${app.trust-proxy:false}")
    private boolean trustProxy;

    private record Compteur(int echecs, Instant expireA) {}

    private final ConcurrentHashMap<String, Compteur> parEmail = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Compteur> parIp = new ConcurrentHashMap<>();

    /** {@code true} si l'e-mail ou l'IP a atteint le nombre d'échecs autorisé. */
    public boolean estBloque(String ip, String email) {
        Instant maintenant = Instant.now();
        return atteint(parEmail, cle(email), maxParEmail, maintenant)
                || atteint(parIp, ip, maxParIp, maintenant);
    }

    public void enregistrerEchec(String ip, String email) {
        Instant maintenant = Instant.now();
        incrementer(parEmail, cle(email), maintenant);
        incrementer(parIp, ip, maintenant);
    }

    public void enregistrerSucces(String email) {
        parEmail.remove(cle(email));
    }

    public String extraireIp(HttpServletRequest request) {
        if (trustProxy) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                return xff.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private static String cle(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean atteint(ConcurrentHashMap<String, Compteur> map, String cle, int max,
                                   Instant maintenant) {
        if (cle == null) {
            return false;
        }
        Compteur c = map.get(cle);
        return c != null && maintenant.isBefore(c.expireA()) && c.echecs() >= max;
    }

    private void incrementer(ConcurrentHashMap<String, Compteur> map, String cle, Instant maintenant) {
        if (cle == null) {
            return;
        }
        map.compute(cle, (k, c) -> c == null || !maintenant.isBefore(c.expireA())
                ? new Compteur(1, maintenant.plusSeconds(fenetreSecondes))
                : new Compteur(c.echecs() + 1, c.expireA()));
    }

    @Scheduled(fixedDelay = 600_000)
    public void nettoyerExpires() {
        Instant maintenant = Instant.now();
        parEmail.values().removeIf(c -> !maintenant.isBefore(c.expireA()));
        parIp.values().removeIf(c -> !maintenant.isBefore(c.expireA()));
    }
}
