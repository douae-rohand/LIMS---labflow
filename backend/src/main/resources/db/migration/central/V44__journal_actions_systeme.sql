-- ============================================================
-- V44 : journal d'audit — actions système
--
-- Une action sans auteur connecté (tâche planifiée, rappel n8n, acteur supprimé) n'était pas
-- enregistrée : utilisateur_id était obligatoire. Elle est désormais conservée, attribuée au
-- « Système » (utilisateur_id NULL).
-- ============================================================

ALTER TABLE journal_audit MODIFY utilisateur_id BIGINT NULL;
