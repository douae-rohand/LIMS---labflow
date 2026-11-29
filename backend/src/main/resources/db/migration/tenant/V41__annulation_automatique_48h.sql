-- ============================================================
-- V41 : demandes arrêtées par le délai de 48 h → ANNULEE
--
-- La règle des 48 h (aucun échantillon reçu, aucun paiement) s'applique à des demandes déjà
-- ACCEPTEES : leur arrêt est une annulation, pas un refus. Les demandes déjà passées en REFUSEE
-- par cette règle sont reconnues à leur motif.
-- ============================================================

UPDATE demande
SET statut = 'ANNULEE'
WHERE statut = 'REFUSEE'
  AND motif LIKE '%dans les 48 h suivant l''enregistrement%';
