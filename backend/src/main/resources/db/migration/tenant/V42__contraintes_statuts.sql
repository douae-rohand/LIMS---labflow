-- ============================================================
-- V42 : contraintes CHECK sur les statuts
--
-- Les statuts étaient du texte libre : une valeur mal écrite (ou une ancienne valeur comme EMISE)
-- passait sans erreur et faisait disparaître l'objet des filtres. Les valeurs autorisées sont celles
-- des énumérations du backend. NULL reste accepté là où il a un sens :
-- ligne_essai.statut NULL = analyse d'une demande pas encore acceptée.
-- À exécuter après V40 (EMISE converti) et V41.
-- ============================================================

ALTER TABLE demande
    ADD CONSTRAINT chk_demande_statut CHECK (statut IN (
        'NOUVEAU', 'ACCEPTEE', 'ECHANTILLONS_RECUS', 'PLANIFIEE', 'EN_COURS',
        'EN_VALIDATION', 'TERMINEE', 'ANNULEE', 'REFUSEE'));

ALTER TABLE ligne_essai
    ADD CONSTRAINT chk_ligne_essai_statut CHECK (statut IS NULL OR statut IN (
        'ATTENTE_ECHANTILLON', 'EN_COURS', 'TERMINE', 'NON_REALISABLE'));

ALTER TABLE facture
    ADD CONSTRAINT chk_facture_statut CHECK (statut IN (
        'IMPAYEE', 'PARTIELLE', 'EN_RETARD', 'PAYEE', 'ANNULEE'));

ALTER TABLE validation
    ADD CONSTRAINT chk_validation_decision CHECK (decision IS NULL OR decision IN (
        'EN_ATTENTE', 'VALIDEE', 'REJETEE', 'REVISION_DEMANDEE'));

ALTER TABLE rapport
    ADD CONSTRAINT chk_rapport_statut CHECK (statut IS NULL OR statut IN (
        'BROUILLON', 'GENERE', 'SIGNE', 'ENVOYE', 'ARCHIVE'));

ALTER TABLE lot
    ADD CONSTRAINT chk_lot_statut CHECK (statut IS NULL OR statut IN ('DISPONIBLE', 'PERIME', 'EPUISE'));
