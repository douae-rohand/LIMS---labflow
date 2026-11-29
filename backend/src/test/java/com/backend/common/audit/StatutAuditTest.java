package com.backend.common.audit;

import com.backend.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatutAuditTest {

    @AfterEach
    void nettoyer() {
        TenantContext.clear();
    }

    @Test
    void litToutesLesFormesEcritesDansLeJournal() {
        assertThat(StatutAudit.extraire("{\"statut\":\"NOUVEAU\"}")).isEqualTo("NOUVEAU");
        assertThat(StatutAudit.extraire("{\"statut\": \"ACCEPTEE\", \"motif\": \"ok\"}")).isEqualTo("ACCEPTEE");
        assertThat(StatutAudit.extraire("\"EN_COURS\"")).isEqualTo("EN_COURS");
        assertThat(StatutAudit.extraire("{\"technicienId\":4}")).isNull();
        assertThat(StatutAudit.extraire("pas du json")).isNull();
        assertThat(StatutAudit.extraire(null)).isNull();
    }

    @Test
    void ecritUnObjetStatut() {
        assertThat(StatutAudit.json("ANNULEE")).isEqualTo("{\"statut\":\"ANNULEE\"}");
    }

    @Test
    void qualifieLesObjetsDuLaboratoireAvecLeSchemaCourant() {
        TenantContext.setCurrentTenant("lims_atlas");
        assertThat(JournalAuditService.qualifier("Demande#24")).isEqualTo("lims_atlas/Demande#24");
        assertThat(JournalAuditService.qualifier("lims_nord/Demande#3")).isEqualTo("lims_nord/Demande#3");
        assertThat(JournalAuditService.qualifier("Utilisateur#5")).isEqualTo("Utilisateur#5");
        assertThat(JournalAuditService.qualifier("Export")).isEqualTo("Export");
    }

    @Test
    void neQualifiePasHorsLaboratoire() {
        assertThat(JournalAuditService.qualifier("Demande#24")).isEqualTo("Demande#24");
    }
}
