-- ============================================================
-- V42 : les dates métier du schéma central ne changent plus à chaque mise à jour
--
-- Même cause que la migration tenant V38 : la première colonne « TIMESTAMP NOT NULL »
-- recevait d'office « ON UPDATE CURRENT_TIMESTAMP ». Seule la mise à jour automatique
-- est retirée ; utilisateur.date_modification la garde volontairement (V27).
-- ============================================================

ALTER TABLE journal_audit       MODIFY date_action   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE notification        MODIFY date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE evenement_metier    MODIFY date_heure    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE demande_integration MODIFY date_demande  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
