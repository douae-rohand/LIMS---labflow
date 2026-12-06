package com.backend.modules.accueil.service;

import com.backend.common.audit.JournalAuditService;
import com.backend.common.exception.BusinessRuleException;
import com.backend.common.tenant.TenantContext;
import com.backend.common.util.Numeroteur;
import com.backend.modules.accueil.dto.CaisseDtos.EncaissementDto;
import com.backend.modules.accueil.dto.CaisseDtos.EncaissementRequest;
import com.backend.modules.accueil.repository.CaisseRepository;
import com.backend.modules.auth.security.UtilisateurPrincipal;
import com.backend.modules.demande.entity.Demande;
import com.backend.modules.facturation.entity.Facture;
import com.backend.modules.facturation.entity.Paiement;
import com.backend.modules.facturation.repository.FactureRepository;
import com.backend.modules.planification.service.LigneTravailAssembleur;
import com.backend.modules.utilisateur.entity.RoleUtilisateur;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Flux de caisse : encaissement partiel puis total, refus, et annulation du jour par contre-passation.
 * Le statut de la facture suit {@code StatutFacture.calculer} (IMPAYEE, PARTIELLE, PAYEE…).
 */
@ExtendWith(MockitoExtension.class)
class CaisseServiceFluxTest {

    @Mock private CaisseRepository caisseRepository;
    @Mock private FactureRepository factureRepository;
    @Mock private LigneTravailAssembleur assembleur;
    @Mock private JournalAuditService journalAuditService;
    @Mock private Numeroteur numeroteur;

    @InjectMocks
    private CaisseService caisseService;

    /** Paiements « en base » de la facture, mis à jour à chaque save. */
    private final List<Paiement> enBase = new ArrayList<>();

    @BeforeEach
    void connecter() {
        UtilisateurPrincipal principal = UtilisateurPrincipal.builder()
                .id(12L).email("accueil@test.local").password("x").role(RoleUtilisateur.ACCUEIL)
                .laboratoireId(1L).nomSchema("lims_labo_a").actif(true).permissions(Set.of()).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        TenantContext.setCurrentTenant("lims_labo_a");
        lenient().when(numeroteur.prochain(anyString(), any())).thenReturn(5, 6, 7);
        lenient().when(assembleur.nomsUtilisateurs(any())).thenReturn(java.util.Map.of());
        lenient().when(caisseRepository.paiementsDes(any())).thenAnswer(invocation -> List.copyOf(enBase));
        lenient().when(caisseRepository.save(any(Paiement.class))).thenAnswer(invocation -> {
            Paiement p = invocation.getArgument(0);
            p.setId(900L + enBase.size());
            enBase.add(p);
            return p;
        });
    }

    @AfterEach
    void nettoyer() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void unEncaissementPartielPuisLeSoldeRendentLaFacturePartiellePuisPayee() {
        Facture facture = facture("IMPAYEE", "300.00");
        preparerFacture(facture);

        EncaissementDto premier = caisseService.encaisser(50L, new EncaissementRequest(new BigDecimal("100"), "ESPECES", null));

        assertEquals("PARTIELLE", facture.getStatut());
        assertEquals(0, new BigDecimal("200.00").compareTo(premier.facture().reste()));
        assertTrue(premier.paiement().code().matches("PAY-\\d{6}-005"), premier.paiement().code());

        caisseService.encaisser(50L, new EncaissementRequest(new BigDecimal("200.00"), "CHEQUE", " CH-778 "));

        assertEquals("PAYEE", facture.getStatut());
        assertEquals("CH-778", enBase.get(1).getReference());
        verify(journalAuditService, org.mockito.Mockito.times(2)).enregistrer(eq("ENCAISSEMENT_FACTURE"),
                eq("Facture"), eq(50L), anyString(), anyString(), anyString(), any(), eq(1L));
    }

    @Test
    void refuseLesEncaissementsInvalidesSansRienEnregistrer() {
        Facture facture = facture("IMPAYEE", "300.00");
        preparerFacture(facture);

        assertEquals("MONTANT_SUPERIEUR_AU_RESTE", assertThrows(BusinessRuleException.class, () ->
                caisseService.encaisser(50L, new EncaissementRequest(new BigDecimal("300.01"), "ESPECES", null))).getCode());
        assertEquals("REFERENCE_OBLIGATOIRE", assertThrows(BusinessRuleException.class, () ->
                caisseService.encaisser(50L, new EncaissementRequest(new BigDecimal("50"), "VIREMENT", "  "))).getCode());

        facture.setStatut("ANNULEE");
        assertEquals("FACTURE_ANNULEE", assertThrows(BusinessRuleException.class, () ->
                caisseService.encaisser(50L, new EncaissementRequest(new BigDecimal("50"), "ESPECES", null))).getCode());

        verify(caisseRepository, never()).save(any());
        verify(journalAuditService, never()).enregistrer(anyString(), anyString(), any(), anyString(),
                anyString(), anyString(), any(), any());
    }

    @Test
    void refuseDEncaisserUneFactureDejaReglee() {
        Facture facture = facture("PAYEE", "300.00");
        enBase.add(paiement(800L, facture, "300.00", Instant.now()));
        preparerFacture(facture);

        assertEquals("FACTURE_DEJA_PAYEE", assertThrows(BusinessRuleException.class, () ->
                caisseService.encaisser(50L, new EncaissementRequest(BigDecimal.ONE, "ESPECES", null))).getCode());
    }

    @Test
    void lAnnulationDuJourContrePasseLeReglementEtLaFactureRedevientImpayee() {
        Facture facture = facture("PAYEE", "300.00");
        Paiement reglement = paiement(800L, facture, "300.00", Instant.now());
        enBase.add(reglement);
        when(caisseRepository.paiement(800L)).thenReturn(Optional.of(reglement));

        EncaissementDto resultat = caisseService.annuler(800L, "  Erreur de montant  ");

        Paiement contre = enBase.get(1);
        assertEquals(0, new BigDecimal("-300.00").compareTo(contre.getMontant()));
        assertTrue(contre.getReference().startsWith("ANNULATION " + reglement.getCode()), contre.getReference());
        assertTrue(contre.getReference().endsWith("Erreur de montant"));
        assertEquals("IMPAYEE", facture.getStatut());
        assertEquals(0, new BigDecimal("300.00").compareTo(resultat.facture().reste()));
        verify(journalAuditService).enregistrer(eq("ANNULATION_ENCAISSEMENT"), eq("Facture"), eq(50L), anyString(),
                anyString(), anyString(), eq("Erreur de montant"), eq(1L));

        // Le règlement d'origine ne peut pas être annulé une seconde fois.
        assertEquals("DEJA_ANNULE", assertThrows(BusinessRuleException.class,
                () -> caisseService.annuler(800L, "Encore")).getCode());
    }

    @Test
    void refuseDAnnulerUnEncaissementDUnAutreJour() {
        Facture facture = facture("PAYEE", "300.00");
        Paiement hier = paiement(800L, facture, "300.00", Instant.now().minus(Duration.ofDays(2)));
        enBase.add(hier);
        when(caisseRepository.paiement(800L)).thenReturn(Optional.of(hier));

        assertEquals("ANNULATION_HORS_DELAI", assertThrows(BusinessRuleException.class,
                () -> caisseService.annuler(800L, "Trop tard")).getCode());
        assertEquals("PAYEE", facture.getStatut());
    }

    // ------------------------------------------------------------------ données

    private void preparerFacture(Facture facture) {
        when(factureRepository.verrouiller(50L)).thenReturn(Optional.of(facture));
        when(caisseRepository.facture(50L)).thenReturn(Optional.of(facture));
    }

    private static Facture facture(String statut, String montant) {
        Demande demande = Demande.builder().id(20L).numero("DEM-20").titre("Bilan").statut("ACCEPTEE").build();
        return Facture.builder().id(50L).numero("FAC-202611-050").statut(statut).montantHt(new BigDecimal(montant))
                .dateFacture(LocalDate.now()).dateEcheance(LocalDate.now().plusDays(30)).demande(demande).build();
    }

    private static Paiement paiement(Long id, Facture facture, String montant, Instant date) {
        return Paiement.builder().id(id).code("PAY-202611-00" + (id - 799)).montant(new BigDecimal(montant))
                .mode("ESPECES").datePaiement(date).facture(facture).encaisseurId(12L).build();
    }
}
