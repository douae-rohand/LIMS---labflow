-- ============================================================
-- V45 : nouveau prélèvement après un échantillon non conforme
--
-- Quand l'accueil reçoit un nouvel échantillon pour une analyse dont l'échantillon
-- était non conforme, le nouvel échantillon garde la trace de celui qu'il remplace.
-- L'échantillon non conforme n'est jamais supprimé : il reste dans l'historique de la demande.
-- ============================================================

ALTER TABLE echantillon
    ADD COLUMN remplace_echantillon_id BIGINT NULL,
    ADD CONSTRAINT fk_echantillon_remplace
        FOREIGN KEY (remplace_echantillon_id) REFERENCES echantillon (id_echantillon);
