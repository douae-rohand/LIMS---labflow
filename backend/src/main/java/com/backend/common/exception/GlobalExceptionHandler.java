package com.backend.common.exception;

import com.backend.common.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;

import java.util.HashMap;
import java.util.Map;

/**
 * Gestionnaire global des exceptions HTTP pour toute l'API REST.
 *
 * <p>Toutes les réponses d'erreur utilisent le format {@link ApiResponse}
 * pour une cohérence maximale côté client.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // -------------------------------------------------------------------------
    // 503 / 429 – Assistant IA indisponible ou fournisseur saturé
    // -------------------------------------------------------------------------

    @ExceptionHandler(com.backend.integration.llm.IaIndisponibleException.class)
    public ResponseEntity<ApiResponse<Void>> handleIaIndisponible(
            com.backend.integration.llm.IaIndisponibleException ex) {
        HttpStatus statut = ex.isQuotaAtteint() ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(statut).body(ApiResponse.error(ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 404 – Ressource introuvable
    // -------------------------------------------------------------------------

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFound(
            ResourceNotFoundException ex, WebRequest request) {
        log.warn("Ressource introuvable [{}] : {}", request.getDescription(false), ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 422 – Règle métier violée
    // -------------------------------------------------------------------------

    @ExceptionHandler(BusinessRuleException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessRule(
            BusinessRuleException ex, WebRequest request) {
        log.warn("Règle métier violée [{}] : {}", ex.getCode(), ex.getMessage());
        if ("REFRESH_TOKEN_REUSE".equals(ex.getCode())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Jeton révoqué ou invalide. Veuillez vous reconnecter."));
        }
        if ("2FA_ALREADY_ACTIVE".equals(ex.getCode())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("[" + ex.getCode() + "] " + ex.getMessage()));
        }
        if ("PERMISSION_INCONNUE".equals(ex.getCode())) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("[" + ex.getCode() + "] " + ex.getMessage()));
        }
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.error("[" + ex.getCode() + "] " + ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 429 – Trop de requêtes / Rate limit
    // -------------------------------------------------------------------------

    @ExceptionHandler(TropDeRequetesException.class)
    public ResponseEntity<ApiResponse<Void>> handleTropDeRequetes(
            TropDeRequetesException ex) {
        log.warn("Trop de requêtes : {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 400 – En-tête X-Tenant-ID absent sur une route qui l'exige
    // -------------------------------------------------------------------------

    @ExceptionHandler(TenantHeaderRequiredException.class)
    public ResponseEntity<ApiResponse<Void>> handleTenantHeaderRequired(
            TenantHeaderRequiredException ex) {
        log.warn("En-tête tenant manquant : {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 403 – Accès tenant non autorisé
    // -------------------------------------------------------------------------

    @ExceptionHandler(UnauthorizedTenantException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnauthorizedTenant(
            UnauthorizedTenantException ex) {
        log.warn("Accès tenant refusé : {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 400 – Validation Bean Validation (@Valid)
    // -------------------------------------------------------------------------

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidation(
            MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String field = (error instanceof FieldError fe) ? fe.getField() : error.getObjectName();
            errors.put(field, error.getDefaultMessage());
        });
        log.debug("Erreurs de validation : {}", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.<Map<String, String>>builder()
                        .success(false)
                        .message("Données de la requête invalides")
                        .data(errors)
                        .build());
    }

    // -------------------------------------------------------------------------
    // 400 – Violation de contrainte JPA / path variable
    // -------------------------------------------------------------------------

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(
            ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
                .map(cv -> cv.getPropertyPath() + " : " + cv.getMessage())
                .reduce("", (a, b) -> a + "; " + b);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Contrainte violée : " + message));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUpload(org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Fichier trop volumineux. Taille maximale : 10 Mo par document."));
    }

    @ExceptionHandler(org.springframework.web.multipart.support.MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingPart(
            org.springframework.web.multipart.support.MissingServletRequestPartException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Document obligatoire manquant : " + ex.getRequestPartName()));
    }

    // -------------------------------------------------------------------------
    // 409 – Conflit : modification simultanée ou doublon refusé par la base
    // -------------------------------------------------------------------------

    /** Doublon ou référence refusés par la base : la cause réelle, pas un message générique. */
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleIntegrite(
            org.springframework.dao.DataIntegrityViolationException ex, WebRequest request) {
        String cause = ex.getMostSpecificCause().getMessage();
        String texte = cause == null ? "" : cause.toLowerCase(java.util.Locale.ROOT);
        log.warn("Contrainte de la base [{}] : {}", request.getDescription(false), cause);
        String message;
        if (texte.contains("duplicate") || texte.contains("unique")) {
            message = texte.contains("uk_patient_cin") || texte.contains("cin")
                    ? "Un patient est déjà enregistré avec ce CIN."
                    : texte.contains("email")
                    ? "Cette adresse e-mail est déjà utilisée."
                    : texte.contains("telephone")
                    ? "Ce numéro de téléphone est déjà utilisé."
                    : texte.contains("code")
                    ? "Ce code est déjà utilisé : choisissez-en un autre."
                    : "Cet enregistrement existe déjà (valeur en double).";
        } else if (texte.contains("foreign key") || texte.contains("a foreign key constraint fails")) {
            message = texte.contains("delete") || texte.contains("cannot delete or update a parent row")
                    ? "Suppression impossible : cet élément est encore utilisé ailleurs (demandes, factures, résultats…)."
                    : "Un élément lié est introuvable : il a peut-être été supprimé. Rechargez la page.";
        } else if (texte.contains("cannot be null") || texte.contains("doesn't have a default value")) {
            message = "Une information obligatoire est manquante.";
        } else if (texte.contains("data too long")) {
            message = "Une valeur saisie est trop longue.";
        } else if (texte.contains("check constraint")) {
            message = "Une valeur saisie n'est pas autorisée (statut ou montant incohérent).";
        } else {
            message = "L'enregistrement a été refusé par la base de données.";
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.error(message));
    }

    @ExceptionHandler({org.springframework.dao.PessimisticLockingFailureException.class,
            org.springframework.orm.ObjectOptimisticLockingFailureException.class})
    public ResponseEntity<ApiResponse<Void>> handleConflit(Exception ex, WebRequest request) {
        log.warn("Conflit [{}] : {}", request.getDescription(false), ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error("L'opération est en conflit avec une autre modification. "
                        + "Rechargez la page et réessayez."));
    }

    // -------------------------------------------------------------------------
    // 404 / 405 – Route inexistante ou méthode non prise en charge
    // -------------------------------------------------------------------------

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleRouteInconnue(
            org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        log.debug("Route inconnue : {}", ex.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error("Ressource introuvable"));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodeNonSupportee(
            org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        log.debug("Méthode non prise en charge : {}", ex.getMethod());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResponse.error("Méthode non prise en charge : " + ex.getMethod()));
    }


    // -------------------------------------------------------------------------
    // 401 – Authentification échouée
    // -------------------------------------------------------------------------

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException ex) {
        log.warn("Échec d'authentification : {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error("Authentification requise : " + ex.getMessage()));
    }

    // -------------------------------------------------------------------------
    // 403 – Accès refusé (Spring Security)
    // -------------------------------------------------------------------------

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Accès refusé : {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("Accès refusé : droits insuffisants"));
    }

    // -------------------------------------------------------------------------
    // 500 – Toute autre exception
    // -------------------------------------------------------------------------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneral(
            Exception ex, WebRequest request) {
        log.error("Erreur inattendue [{}]", request.getDescription(false), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(causeInterne(ex)));
    }

    /**
     * Cause lisible d'une erreur inattendue (sans trace ni requête SQL) : base injoignable, délai,
     * fichier, donnée absente… L'incident complet reste dans les journaux du serveur.
     */
    private static String causeInterne(Throwable ex) {
        Throwable racine = ex;
        while (racine.getCause() != null && racine.getCause() != racine) {
            racine = racine.getCause();
        }
        String message = racine.getMessage() == null ? "" : racine.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (racine instanceof java.net.ConnectException || message.contains("communications link failure")
                || message.contains("connection refused") || ex instanceof org.springframework.jdbc.CannotGetJdbcConnectionException) {
            return "La base de données est injoignable : vérifiez que MySQL/MariaDB est démarré.";
        }
        if (racine instanceof java.net.SocketTimeoutException || message.contains("timed out") || message.contains("timeout")) {
            return "Un service externe n'a pas répondu à temps (base de données, e-mail ou stockage). Réessayez.";
        }
        if (racine instanceof java.nio.file.NoSuchFileException || racine instanceof java.io.FileNotFoundException) {
            return "Un fichier attendu est introuvable sur le serveur (document supprimé ou déplacé).";
        }
        if (racine instanceof java.nio.file.AccessDeniedException) {
            return "Le serveur n'a pas le droit d'écrire ou de lire le dossier des documents.";
        }
        if (racine instanceof jakarta.mail.MessagingException || message.contains("smtp") || message.contains("mail")) {
            return "L'envoi de l'e-mail a échoué : vérifiez la configuration SMTP (MAIL_*) du serveur.";
        }
        if (racine instanceof NullPointerException) {
            return "Une donnée attendue est absente (enregistrement incomplet). L'incident est enregistré dans les journaux.";
        }
        if (racine instanceof java.sql.SQLSyntaxErrorException || message.contains("unknown column") || message.contains("doesn't exist")) {
            return "La structure de la base n'est pas à jour : redémarrez le serveur pour appliquer les migrations.";
        }
        return "Erreur interne du serveur (" + racine.getClass().getSimpleName() + "). L'incident est enregistré dans les journaux.";
    }
}
