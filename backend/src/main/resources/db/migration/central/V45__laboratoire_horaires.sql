-- ============================================================
-- V45 : horaires d'ouverture du laboratoire (annuaire public, filtre « ouvert maintenant »)
--
-- Sept plages séparées par « ; », du lundi au dimanche, au format HH:MM-HH:MM ;
-- une plage vide = fermé ce jour-là. NULL = horaires non communiqués.
-- Exemple : 08:00-18:00;08:00-18:00;08:00-18:00;08:00-18:00;08:00-18:00;08:00-12:00;
-- Saisis par l'administrateur du laboratoire dans ses paramètres.
-- ============================================================

ALTER TABLE laboratoire ADD COLUMN horaires VARCHAR(120) NULL DEFAULT NULL;
