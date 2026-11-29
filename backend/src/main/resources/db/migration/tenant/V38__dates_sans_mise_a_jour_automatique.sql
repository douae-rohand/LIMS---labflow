-- ============================================================
-- V38 : les dates métier ne changent plus à chaque mise à jour de la ligne
--
-- Avec explicit_defaults_for_timestamp = 0 (MariaDB/XAMPP), la première colonne
-- « TIMESTAMP NOT NULL » d'une table reçoit d'office
-- « DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP ». Chaque UPDATE qui ne
-- la fixe pas la remplaçait par l'heure courante : la date de soumission d'une
-- demande devenait l'heure de son dernier changement de statut.
--
-- La valeur par défaut est conservée, seule la mise à jour automatique disparaît.
-- ============================================================

ALTER TABLE demande          MODIFY date_soumission TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE validation       MODIFY date_validation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE paiement         MODIFY date_paiement   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE synthese_ia      MODIFY date_generation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE evenement_metier MODIFY date_heure      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;

-- Rétablit la vraie date de soumission depuis le journal central (action CREATION_DEMANDE,
-- objet « <schéma>/Demande#<id> »). Les demandes sans trace de création restent inchangées.
UPDATE demande d
JOIN (
    SELECT CAST(SUBSTRING_INDEX(j.objet, '#', -1) AS UNSIGNED) AS id_demande,
           MIN(j.date_action) AS date_creation
    FROM lims_central.journal_audit j
    WHERE j.action = 'CREATION_DEMANDE'
      AND j.objet LIKE CONCAT(DATABASE(), '/Demande#%')
    GROUP BY CAST(SUBSTRING_INDEX(j.objet, '#', -1) AS UNSIGNED)
) creation ON creation.id_demande = d.id_demande
SET d.date_soumission = creation.date_creation
WHERE d.date_soumission <> creation.date_creation;
