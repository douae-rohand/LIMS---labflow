package com.backend.modules.rapport.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RapportPdfServiceTest {

    private final RapportPdfService service = new RapportPdfService();

    @Test
    void imprimeLIdentiteDuPatientEtLesEchantillons() throws Exception {
        Instant emission = Instant.parse("2026-11-20T10:00:00Z");
        RapportPdfService.DonneesRapport donnees = new RapportPdfService.DonneesRapport(
                new RapportPdfService.Laboratoire("Laboratoire Test", null, null, null),
                "RAP-1", 1, "202611-001", "Bilan", "Clinique Test", emission,
                List.of(new RapportPdfService.LigneRapport("Glycémie", "Enzymatique", "0,95", "g/L",
                        "0,7 – 1,1", "Conforme", "Responsable")),
                null, null, true, null, List.of(),
                new RapportPdfService.PatientRapport("PAT-202611-001", "ALAMI Sara",
                        LocalDate.of(1990, 5, 12), "F"),
                List.of(new RapportPdfService.EchantillonRapport("ECH-202611-004", "Sang veineux",
                        Instant.parse("2026-11-19T08:30:00Z"), "Conforme")));

        byte[] pdf = service.generer(donnees);

        String texte = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
        assertThat(texte).contains("ALAMI Sara", "PAT-202611-001", "12/05/1990 (36 ans)", "Féminin",
                "ECH-202611-004", "Sang veineux");
    }

    @Test
    void sansPatientNiEchantillonLeRapportResteValide() {
        RapportPdfService.DonneesRapport donnees = new RapportPdfService.DonneesRapport(
                new RapportPdfService.Laboratoire("Laboratoire Test", null, null, null),
                "RAP-2", 1, "202611-002", "Eau", "Entreprise", Instant.now(),
                List.of(), null, null, true, null, List.of(), null, List.of());

        assertThat(service.generer(donnees)).isNotEmpty();
    }

    @Test
    void imprimeLaMentionDeVersionCorrigee() throws Exception {
        RapportPdfService.DonneesRapport donnees = new RapportPdfService.DonneesRapport(
                new RapportPdfService.Laboratoire("Laboratoire Test", null, null, null),
                "RAP-3", 2, "202611-003", "Bilan", "Clinique", Instant.now(),
                List.of(), "Responsable", Instant.now(), false, null, List.of(), null, List.of(),
                "VERSION CORRIGÉE — annule et remplace la version 1. Motif : erreur de saisie.");

        String texte = new PdfTextExtractor(new PdfReader(service.generer(donnees))).getTextFromPage(1);
        assertThat(texte).contains("(version 2)", "annule et remplace la version 1", "erreur de saisie");
    }

    @Test
    void formateLeSexeEtLAge() {
        assertThat(RapportPdfService.sexe("M")).isEqualTo("Masculin");
        assertThat(RapportPdfService.sexe(null)).isEqualTo("—");
        assertThat(RapportPdfService.naissance(LocalDate.of(2020, 1, 1), Instant.parse("2026-11-28T00:00:00Z")))
                .isEqualTo("01/01/2020 (6 ans)");
    }
}
