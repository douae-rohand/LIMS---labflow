-- ============================================================
-- V43 : un seul format d'objet dans le journal et un laboratoire sur chaque action de laboratoire
--
-- Certaines actions écrivaient « Demande#24 », d'autres « lims_atlas/Demande#24 ». L'historique
-- d'une demande ne lit que la seconde forme : réception, affectation, démarrage ou validation
-- n'y apparaissaient pas. Le code écrit désormais toujours « <schéma>/<Type>#<id> » ; cette
-- migration aligne les lignes existantes. date_action n'est plus mise à jour automatiquement (V42).
-- ============================================================

-- 1. Laboratoire déduit du schéma de l'objet.
UPDATE journal_audit j
JOIN laboratoire l ON l.nom_schema = SUBSTRING_INDEX(j.objet, '/', 1)
SET j.laboratoire_id = l.id_laboratoire
WHERE j.laboratoire_id IS NULL
  AND j.objet LIKE 'lims\_%/%';

-- 2. Sinon, laboratoire de l'auteur de l'action.
UPDATE journal_audit j
JOIN utilisateur u ON u.id_utilisateur = j.utilisateur_id
SET j.laboratoire_id = u.laboratoire_id
WHERE j.laboratoire_id IS NULL
  AND u.laboratoire_id IS NOT NULL;

-- 3. Objets d'un laboratoire écrits sans schéma : préfixe du schéma de leur laboratoire.
UPDATE journal_audit j
JOIN laboratoire l ON l.id_laboratoire = j.laboratoire_id
SET j.objet = CONCAT(l.nom_schema, '/', j.objet)
WHERE j.objet NOT LIKE '%/%'
  AND SUBSTRING_INDEX(j.objet, '#', 1) IN (
      'Demande', 'LigneEssai', 'Echantillon', 'Rapport', 'Facture', 'Paiement', 'Avoir',
      'Essai', 'Domaine', 'Lot', 'Produit', 'MouvementStock', 'Patient', 'Client',
      'Planification', 'Validation', 'NonConformite', 'EnqueteSatisfaction', 'PieceJointe')
  AND CHAR_LENGTH(l.nom_schema) + 1 + CHAR_LENGTH(j.objet) <= 100;
