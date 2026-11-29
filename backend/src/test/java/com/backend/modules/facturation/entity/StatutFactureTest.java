package com.backend.modules.facturation.entity;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class StatutFactureTest {

    private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 11, 28);
    private static final LocalDate DEMAIN = AUJOURDHUI.plusDays(1);
    private static final LocalDate HIER = AUJOURDHUI.minusDays(1);

    private static StatutFacture statut(String stocke, String montant, String paye, LocalDate echeance) {
        return StatutFacture.calculer(stocke, new BigDecimal(montant), new BigDecimal(paye), echeance, AUJOURDHUI);
    }

    @Test
    void calculeLeStatutSelonPaiementsEtEcheance() {
        assertThat(statut("IMPAYEE", "150", "0", DEMAIN)).isEqualTo(StatutFacture.IMPAYEE);
        assertThat(statut("IMPAYEE", "150", "50", DEMAIN)).isEqualTo(StatutFacture.PARTIELLE);
        assertThat(statut("PARTIELLE", "230", "100", HIER)).isEqualTo(StatutFacture.EN_RETARD);
        assertThat(statut("IMPAYEE", "230", "0", HIER)).isEqualTo(StatutFacture.EN_RETARD);
        assertThat(statut("EN_RETARD", "150", "150", HIER)).isEqualTo(StatutFacture.PAYEE);
        assertThat(statut("PAYEE", "150", "0", DEMAIN)).isEqualTo(StatutFacture.IMPAYEE);
        assertThat(statut("ANNULEE", "150", "0", HIER)).isEqualTo(StatutFacture.ANNULEE);
    }

    @Test
    void lAncienStatutEmiseEstLuCommeImpayee() {
        assertThat(StatutFacture.depuis("EMISE")).isEqualTo(StatutFacture.IMPAYEE);
        assertThat(StatutFacture.depuis("PARTIELLE")).isEqualTo(StatutFacture.PARTIELLE);
    }
}
