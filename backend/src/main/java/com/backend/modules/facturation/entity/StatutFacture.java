package com.backend.modules.facturation.entity;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Statut d'une facture, déduit des paiements et de l'échéance par {@link #calculer}.
 *
 * <ul>
 *   <li>IMPAYEE : rien n'est payé, échéance non dépassée ;</li>
 *   <li>PARTIELLE : une partie est payée, échéance non dépassée ;</li>
 *   <li>EN_RETARD : il reste un montant dû après l'échéance (payée en partie ou non) ;</li>
 *   <li>PAYEE : les paiements couvrent le montant ;</li>
 *   <li>ANNULEE : annulée par un avoir, plus rien n'est dû.</li>
 * </ul>
 */
public enum StatutFacture {
    IMPAYEE, PARTIELLE, EN_RETARD, PAYEE,
    /** Annulée par un avoir : plus rien n'est dû, la facture reste conservée et numérotée. */
    ANNULEE;

    public static StatutFacture depuis(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        return switch (valeur.trim()) {
            // EMISE et ENVOYEE : anciennes valeurs, une facture émise non payée est impayée.
            case "BROUILLON", "IMPAYEE", "ENVOYEE", "EMISE" -> IMPAYEE;
            case "PARTIELLE" -> PARTIELLE;
            case "ANNULEE" -> ANNULEE;
            case "PAYEE" -> PAYEE;
            case "EN_RETARD" -> EN_RETARD;
            default -> null;
        };
    }

    /** Statut d'une facture selon le montant dû, la somme payée et l'échéance. */
    public static StatutFacture calculer(String statutStocke, BigDecimal montant, BigDecimal paye,
                                         LocalDate echeance, LocalDate aujourdhui) {
        if (ANNULEE.name().equals(statutStocke)) {
            return ANNULEE;
        }
        BigDecimal du = montant == null ? BigDecimal.ZERO : montant;
        BigDecimal regle = paye == null ? BigDecimal.ZERO : paye;
        if (regle.compareTo(du) >= 0) {
            return PAYEE;
        }
        if (echeance != null && echeance.isBefore(aujourdhui)) {
            return EN_RETARD;
        }
        return regle.signum() > 0 ? PARTIELLE : IMPAYEE;
    }
}
