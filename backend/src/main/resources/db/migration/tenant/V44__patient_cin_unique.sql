-- ============================================================
-- V44 : le CIN identifie un seul patient dans le laboratoire
--
-- Le CIN est enregistré en majuscules, sans espaces ; une valeur vide devient NULL
-- (plusieurs patients peuvent ne pas avoir de CIN). L'index unique empêche deux fiches
-- pour la même personne, en plus du contrôle fait à l'enregistrement.
-- ============================================================

UPDATE patient SET cin = UPPER(TRIM(cin)) WHERE cin IS NOT NULL;
UPDATE patient SET cin = NULL WHERE cin = '';

ALTER TABLE patient ADD CONSTRAINT uk_patient_cin UNIQUE (cin);
