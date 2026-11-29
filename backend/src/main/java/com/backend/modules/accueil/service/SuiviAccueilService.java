package com.backend.modules.accueil.service;

import com.backend.common.audit.JournalAudit;
import com.backend.common.audit.JournalAuditRepository;
import com.backend.common.dto.PageResponse;
import com.backend.common.tenant.TenantContext;
import com.backend.common.tenant.TenantExecutor;
import com.backend.modules.accueil.repository.CaisseRepository;
import com.backend.modules.demande.dto.AnalyseDemandeeDto;
import com.backend.modules.demande.dto.DemandeLaboratoireDto;
import com.backend.modules.demande.dto.DemandeResumeDto;
import com.backend.modules.demande.service.DemandeService;
import com.backend.modules.facturation.entity.Facture;
import com.backend.modules.facturation.entity.Paiement;
import com.backend.modules.facturation.entity.StatutFacture;
import com.backend.modules.rapport.entity.Rapport;
import com.backend.modules.rapport.repository.RapportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Suivi des demandes en lecture seule pour l'accueil : renseigner un client au guichet
 * (statut, historique, échantillons, analyses, facture, rapport) sans pouvoir rien modifier.
 */
@Service
@RequiredArgsConstructor
public class SuiviAccueilService {

    private static final Map<String, String> LIBELLES = Map.ofEntries(
            Map.entry("CREATION_DEMANDE", "Demande soumise"),
            Map.entry("ACCEPTATION_DEMANDE", "Demande acceptée"),
            Map.entry("REFUS_DEMANDE", "Demande refusée"),
            Map.entry("REFUS_AUTOMATIQUE_DEMANDE", "Annulée automatiquement (48 h sans échantillon)"),
            Map.entry("REVISION_RAPPORT", "Rapport en correction"),
            Map.entry("ANNULATION_AUTOMATIQUE_DEMANDE", "Annulée automatiquement (48 h sans échantillon)"),
            Map.entry("DEMANDE_ANNULEE_NON_REALISABLE", "Annulée : aucune analyse réalisable"),
            Map.entry("ANNULATION_DEMANDE", "Demande annulée par le client"),
            Map.entry("CHANGEMENT_STATUT_DEMANDE", "Changement de statut"));

    private final DemandeService demandeService;
    private final CaisseRepository caisseRepository;
    private final RapportRepository rapportRepository;
    private final JournalAuditRepository journalAuditRepository;
    private final TenantExecutor tenantExecutor;

    public record EtapeDto(String libelle, String action, String statutAvant, String statutApres, String motif,
                           Instant date, String acteur) {
    }

    public record AvancementDto(int analyses, int attenteEchantillon, int aDemarrer, int enCours, int terminees, int nonRealisables) {
    }

    public record FactureResumeDto(Long id, String numero, BigDecimal montant, BigDecimal paye, BigDecimal reste,
                                   String statut) {
    }

    /**
     * Dernière version du rapport. {@code aRemettre} : patient sans compte, rapport libéré, pas encore
     * remis (le bouton de remise reste soumis au règlement de la facture).
     */
    public record RapportResumeDto(String numero, Integer version, String statut, Instant dateSignature, boolean diffuse,
                                   Instant dateEnvoi, Instant dateRemise, String remisA, boolean patientSansCompte) {
        public static boolean estDiffuse(String statut) {
            return "ENVOYE".equals(statut) || "ARCHIVE".equals(statut);
        }
    }

    public record SuiviDemandeDto(DemandeLaboratoireDto demande, AvancementDto avancement, List<EtapeDto> historique,
                                  FactureResumeDto facture, RapportResumeDto rapport) {
    }

    public PageResponse<DemandeResumeDto> lister(String q, String statut, int page, int size) {
        return demandeService.listerPourLaboratoire(q, statut, "dateSoumission", "desc", page, size);
    }

    @Transactional(readOnly = true)
    public SuiviDemandeDto detail(Long demandeId) {
        DemandeLaboratoireDto demande = demandeService.detailLaboratoire(demandeId);
        List<AnalyseDemandeeDto> analyses = demande.getAnalyses() == null ? List.of() : demande.getAnalyses();
        AvancementDto avancement = new AvancementDto(analyses.size(),
                compterNonDemarrees(analyses, false), compterNonDemarrees(analyses, true),
                compter(analyses, "EN_COURS"), compter(analyses, "TERMINE"), compter(analyses, "NON_REALISABLE"));

        FactureResumeDto facture = caisseRepository.facturesDeLaDemande(demandeId).stream().findFirst()
                .map(this::resumeFacture).orElse(null);
        RapportResumeDto rapport = rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(demandeId)).stream()
                .findFirst()
                .map(r -> new RapportResumeDto(r.getNumero(), r.getVersion() == null ? 1 : r.getVersion().intValue(),
                        r.getStatut(), r.getDateSignature(), RapportResumeDto.estDiffuse(r.getStatut()),
                        r.getDateEnvoi(), r.getDateRemise(), r.getRemisA(), demande.getClient() == null))
                .orElse(null);

        String objet = TenantContext.getCurrentTenant() + "/Demande#" + demandeId;
        List<EtapeDto> historique = tenantExecutor.inCentral(() -> journalAuditRepository
                .findByObjet(objet, PageRequest.of(0, 100, Sort.by(Sort.Direction.ASC, "dateAction")))
                .getContent().stream()
                .map(SuiviAccueilService::etape)
                .toList());
        return new SuiviDemandeDto(demande, avancement, historique, facture, rapport);
    }

    private FactureResumeDto resumeFacture(Facture f) {
        BigDecimal paye = caisseRepository.paiementsDes(List.of(f.getId())).stream()
                .map(Paiement::getMontant).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal reste = StatutFacture.PAYEE.name().equals(f.getStatut())
                || StatutFacture.ANNULEE.name().equals(f.getStatut()) ? BigDecimal.ZERO
                : f.getMontantHt().subtract(paye).max(BigDecimal.ZERO);
        return new FactureResumeDto(f.getId(), f.getNumero(), f.getMontantHt(), paye, reste, f.getStatut());
    }

    private static int compter(List<AnalyseDemandeeDto> analyses, String statut) {
        return (int) analyses.stream().filter(a -> statut.equals(a.getStatut())).count();
    }

    /**
     * Analyses pas encore démarrées, selon qu'un échantillon conforme est reçu ou non. Le statut reste
     * ATTENTE_ECHANTILLON (ou absent, depuis le panier) jusqu'au démarrage par le technicien.
     */
    private static int compterNonDemarrees(List<AnalyseDemandeeDto> analyses, boolean echantillonConforme) {
        return (int) analyses.stream()
                .filter(a -> a.getStatut() == null || "ATTENTE_ECHANTILLON".equals(a.getStatut()))
                .filter(a -> "CONFORME".equals(a.getEtatEchantillon()) == echantillonConforme)
                .count();
    }

    private static EtapeDto etape(JournalAudit ja) {
        String acteur = ja.getUtilisateur() == null ? "Système" : ja.getUtilisateur().getNomComplet();
        return new EtapeDto(LIBELLES.getOrDefault(ja.getAction(), ja.getAction()), ja.getAction(),
                statut(ja.getValeurAvant()), statut(ja.getValeurApres()), ja.getMotif(), ja.getDateAction(), acteur);
    }

    private static String statut(String json) {
        return com.backend.common.audit.StatutAudit.extraire(json);
    }
}
