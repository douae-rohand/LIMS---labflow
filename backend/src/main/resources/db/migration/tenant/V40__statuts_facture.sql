-- ============================================================
-- V40 : statuts de facture recalculés
--
-- EMISE n'est plus utilisé : une facture émise non payée est IMPAYEE.
-- PARTIELLE : une partie est payée, l'échéance n'est pas dépassée.
-- EN_RETARD : il reste un montant dû après l'échéance, payée en partie ou non.
-- PAYEE : les paiements couvrent le montant. ANNULEE (avoir) reste inchangé.
-- ============================================================

UPDATE facture f
LEFT JOIN (SELECT facture_id, SUM(montant) AS paye FROM paiement GROUP BY facture_id) p
       ON p.facture_id = f.id_facture
SET f.statut = CASE
        WHEN COALESCE(p.paye, 0) >= f.montant_ht THEN 'PAYEE'
        WHEN f.date_echeance IS NOT NULL AND f.date_echeance < CURDATE() THEN 'EN_RETARD'
        WHEN COALESCE(p.paye, 0) > 0 THEN 'PARTIELLE'
        ELSE 'IMPAYEE'
    END
WHERE f.statut IS NULL OR f.statut <> 'ANNULEE';
