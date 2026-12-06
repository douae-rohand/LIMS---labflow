package com.backend.modules.rapport.service;

import com.backend.common.audit.JournalAuditService;
import com.backend.common.exception.BusinessRuleException;
import com.backend.common.tenant.TenantContext;
import com.backend.modules.auth.security.UtilisateurPrincipal;
import com.backend.modules.client.entity.Client;
import com.backend.modules.demande.entity.Demande;
import com.backend.modules.demande.entity.StatutDemande;
import com.backend.modules.demande.repository.DemandeRepository;
import com.backend.modules.essai.entity.LigneEssai;
import com.backend.modules.essai.entity.StatutEssai;
import com.backend.modules.essai.repository.LigneEssaiRepository;
import com.backend.modules.facturation.entity.Facture;
import com.backend.modules.facturation.repository.FactureRepository;
import com.backend.modules.notification.service.NotificationsLaboratoire;
import com.backend.modules.rapport.entity.Rapport;
import com.backend.modules.rapport.entity.RapportLigne;
import com.backend.modules.rapport.repository.RapportLigneRepository;
import com.backend.modules.rapport.repository.RapportRepository;
import com.backend.modules.utilisateur.entity.RoleUtilisateur;
import com.backend.modules.validation.entity.Validation;
import com.backend.modules.validation.repository.ValidationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Flux de fin de demande : correction d'un rapport (version corrigée) et remise au patient au guichet.
 */
@ExtendWith(MockitoExtension.class)
class RapportServiceFluxTest {

    @Mock private RapportRepository rapportRepository;
    @Mock private RapportLigneRepository rapportLigneRepository;
    @Mock private DemandeRepository demandeRepository;
    @Mock private LigneEssaiRepository ligneEssaiRepository;
    @Mock private ValidationRepository validationRepository;
    @Mock private JournalAuditService journalAuditService;
    @Mock private FactureRepository factureRepository;
    @Mock private NotificationsLaboratoire notificationsLaboratoire;

    @InjectMocks
    private RapportService rapportService;

    @BeforeEach
    void connecter() {
        UtilisateurPrincipal principal = UtilisateurPrincipal.builder()
                .id(7L).email("resp@test.local").password("x").role(RoleUtilisateur.RESPONSABLE)
                .laboratoireId(1L).nomSchema("lims_labo_a").actif(true)
                .permissions(Set.of("RAPPORTS_GERER")).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        TenantContext.setCurrentTenant("lims_labo_a");
    }

    @AfterEach
    void nettoyer() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    // ------------------------------------------------------------------ révision

    @Test
    void laRevisionArchiveLeRapportEtRenvoieLesAnalysesCocheesAuTechnicien() {
        Demande demande = demande(10L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(4L, demande, "ENVOYE");
        LigneEssai glycemie = ligne(31L, demande, StatutEssai.TERMINE);
        LigneEssai uree = ligne(32L, demande, StatutEssai.TERMINE);
        preparerRevision(rapport, glycemie, uree);

        rapportService.reviser(4L, "  Erreur de saisie de la glycémie  ", List.of(31L, 31L));

        assertEquals("ARCHIVE", rapport.getStatut());
        assertEquals("Erreur de saisie de la glycémie", rapport.getMotifRevision());
        assertNotNull(rapport.getDateEnvoi(), "la date d'envoi manquante est reprise de la signature");
        assertEquals(StatutEssai.EN_COURS, glycemie.getStatut());
        assertNull(glycemie.getDateFin());
        assertEquals(StatutEssai.TERMINE, uree.getStatut(), "une analyse non cochée ne bouge pas");
        assertEquals(StatutDemande.EN_COURS.name(), demande.getStatut());

        ArgumentCaptor<Validation> validation = ArgumentCaptor.forClass(Validation.class);
        verify(validationRepository).save(validation.capture());
        assertEquals("REVISION_DEMANDEE", validation.getValue().getDecision());
        assertEquals(2, validation.getValue().getNiveau());
        verify(notificationsLaboratoire).notifierUtilisateurApresCommit(eq(70L), eq("RESULTAT_A_CORRIGER"),
                anyString(), anyString(), eq("/app/essais/31"));
        verify(journalAuditService).enregistrer(eq("REVISION_RAPPORT"), eq("Rapport"), eq(4L), anyString(),
                anyString(), anyString(), anyString(), eq(1L));
    }

    @Test
    void sansAnalyseACorrigerLaDemandeRepasseEnValidation() {
        Demande demande = demande(10L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(4L, demande, "SIGNE");
        preparerRevision(rapport, ligne(31L, demande, StatutEssai.TERMINE));

        rapportService.reviser(4L, "Erreur sur l'identité du patient", List.of());

        assertEquals("ARCHIVE", rapport.getStatut());
        assertNull(rapport.getDateEnvoi(), "un rapport seulement signé n'a pas de date d'envoi");
        assertEquals(StatutDemande.EN_VALIDATION.name(), demande.getStatut());
        verify(validationRepository, never()).save(any());
    }

    @Test
    void refuseLaRevisionDUneVersionDejaRemplacee() {
        Demande demande = demande(10L, StatutDemande.TERMINEE, null);
        Rapport ancien = rapport(4L, demande, "ARCHIVE");
        Rapport recent = rapport(9L, demande, "SIGNE");
        when(rapportRepository.findById(4L)).thenReturn(Optional.of(ancien));
        when(rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(10L))).thenReturn(List.of(recent, ancien));

        BusinessRuleException erreur = assertThrows(BusinessRuleException.class,
                () -> rapportService.reviser(4L, "Motif valable", List.of()));
        assertEquals("RAPPORT_REMPLACE", erreur.getCode());
    }

    @Test
    void refuseUnMotifTropCourtEtUneAnalyseHorsRapport() {
        Demande demande = demande(10L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(4L, demande, "ENVOYE");
        when(rapportRepository.findById(4L)).thenReturn(Optional.of(rapport));
        when(rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(10L))).thenReturn(List.of(rapport));
        when(rapportLigneRepository.findByRapport_Id(4L)).thenReturn(List.of(
                RapportLigne.builder().rapport(rapport).ligneEssai(ligne(31L, demande, StatutEssai.TERMINE)).build()));

        assertEquals("MOTIF_OBLIGATOIRE", assertThrows(BusinessRuleException.class,
                () -> rapportService.reviser(4L, " ab ", List.of())).getCode());
        assertEquals("ANALYSE_HORS_RAPPORT", assertThrows(BusinessRuleException.class,
                () -> rapportService.reviser(4L, "Motif valable", List.of(99L))).getCode());
        assertEquals("ENVOYE", rapport.getStatut(), "rien n'est modifié quand la révision est refusée");
    }

    @Test
    void refuseLaRevisionDUnRapportNonSigne() {
        Demande demande = demande(10L, StatutDemande.EN_VALIDATION, null);
        Rapport rapport = rapport(4L, demande, "GENERE");
        when(rapportRepository.findById(4L)).thenReturn(Optional.of(rapport));
        when(rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(10L))).thenReturn(List.of(rapport));

        assertEquals("RAPPORT_NON_SIGNE", assertThrows(BusinessRuleException.class,
                () -> rapportService.reviser(4L, "Motif valable", List.of())).getCode());
    }

    // ------------------------------------------------------------------ remise au patient

    @Test
    void remetLeRapportAuPatientQuandLaFactureEstReglee() {
        Demande demande = demande(20L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(5L, demande, "ENVOYE");
        preparerRemise(demande, rapport, facture(50L, "PAYEE", "300.00"), "300.00");

        rapportService.remettreAuPatient(20L, "  Mme Bennani (mère)  ");

        assertNotNull(rapport.getDateRemise());
        assertEquals(7L, rapport.getRemisPar());
        assertEquals("Mme Bennani (mère)", rapport.getRemisA());
        verify(journalAuditService).enregistrer(eq("REMISE_RAPPORT"), eq("Rapport"), eq(5L), anyString(),
                isNull(), anyString(), anyString(), eq(1L));
    }

    @Test
    void sansNomLaRemiseEstFaiteAuPatient() {
        Demande demande = demande(20L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(5L, demande, "ENVOYE");
        preparerRemise(demande, rapport, facture(50L, "ANNULEE", "300.00"), null);

        rapportService.remettreAuPatient(20L, " ");

        assertEquals("Patient", rapport.getRemisA());
    }

    @Test
    void refuseLaRemiseTantQueLaFactureNEstPasReglee() {
        Demande demande = demande(20L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(5L, demande, "ENVOYE");
        preparerRemise(demande, rapport, facture(50L, "PARTIELLE", "300.00"), "100.00");

        BusinessRuleException erreur = assertThrows(BusinessRuleException.class,
                () -> rapportService.remettreAuPatient(20L, null));
        assertEquals("FACTURE_NON_REGLEE", erreur.getCode());
        assertNull(rapport.getDateRemise());
    }

    @Test
    void refuseUneSecondeRemise() {
        Demande demande = demande(20L, StatutDemande.TERMINEE, null);
        Rapport rapport = rapport(5L, demande, "ENVOYE");
        rapport.setDateRemise(Instant.parse("2026-11-20T10:00:00Z"));
        preparerRemise(demande, rapport, facture(50L, "PAYEE", "300.00"), "300.00");

        assertEquals("RAPPORT_DEJA_REMIS", assertThrows(BusinessRuleException.class,
                () -> rapportService.remettreAuPatient(20L, null)).getCode());
    }

    @Test
    void refuseLaRemiseDUnRapportNonLibereOuDUneDemandeClient() {
        Demande patient = demande(20L, StatutDemande.EN_VALIDATION, null);
        when(demandeRepository.findById(20L)).thenReturn(Optional.of(patient));
        when(rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(20L)))
                .thenReturn(List.of(rapport(5L, patient, "SIGNE")));
        assertEquals("RAPPORT_NON_DISPONIBLE", assertThrows(BusinessRuleException.class,
                () -> rapportService.remettreAuPatient(20L, null)).getCode());

        Demande client = demande(21L, StatutDemande.TERMINEE,
                Client.builder().id(3L).code("CLI-1").raisonSociale("Atlas").build());
        when(demandeRepository.findById(21L)).thenReturn(Optional.of(client));
        assertEquals("REMISE_INUTILE", assertThrows(BusinessRuleException.class,
                () -> rapportService.remettreAuPatient(21L, null)).getCode());
    }

    // ------------------------------------------------------------------ données

    private void preparerRevision(Rapport rapport, LigneEssai... lignes) {
        Long demandeId = rapport.getDemande().getId();
        when(rapportRepository.findById(rapport.getId())).thenReturn(Optional.of(rapport));
        when(demandeRepository.findByIdForUpdate(demandeId)).thenReturn(Optional.of(rapport.getDemande()));
        when(rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(demandeId))).thenReturn(List.of(rapport));
        when(rapportLigneRepository.findByRapport_Id(rapport.getId())).thenReturn(java.util.Arrays.stream(lignes)
                .map(l -> RapportLigne.builder().rapport(rapport).ligneEssai(l).build()).toList());
    }

    private void preparerRemise(Demande demande, Rapport rapport, Facture facture, String paye) {
        when(demandeRepository.findById(demande.getId())).thenReturn(Optional.of(demande));
        when(rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(demande.getId()))).thenReturn(List.of(rapport));
        when(factureRepository.findByDemande_Id(demande.getId())).thenReturn(List.of(facture));
        if (paye != null) {
            when(factureRepository.montantPaye(anyLong())).thenReturn(new BigDecimal(paye));
        }
    }

    private static Demande demande(Long id, StatutDemande statut, Client client) {
        return Demande.builder().id(id).numero("DEM-" + id).titre("Bilan").statut(statut.name()).client(client).build();
    }

    private static Rapport rapport(Long id, Demande demande, String statut) {
        return Rapport.builder().id(id).numero("RAP-" + demande.getId()).statut(statut).demande(demande)
                .dateEmission(Instant.parse("2026-11-18T09:00:00Z"))
                .dateSignature(Instant.parse("2026-11-18T10:00:00Z")).build();
    }

    private static LigneEssai ligne(Long id, Demande demande, StatutEssai statut) {
        return LigneEssai.builder().id(id).code("LE-" + id).statut(statut).demande(demande).technicienId(70L)
                .dateFin(Instant.parse("2026-11-17T16:00:00Z")).build();
    }

    private static Facture facture(Long id, String statut, String montant) {
        return Facture.builder().id(id).statut(statut).montantHt(new BigDecimal(montant)).build();
    }
}
