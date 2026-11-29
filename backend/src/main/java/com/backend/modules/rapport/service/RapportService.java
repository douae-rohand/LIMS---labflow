package com.backend.modules.rapport.service;

import com.backend.common.audit.JournalAuditService;
import com.backend.common.exception.BusinessRuleException;
import com.backend.common.exception.ResourceNotFoundException;
import com.backend.common.security.ProprieteClient;
import com.backend.common.security.SecurityUtils;
import com.backend.common.tenant.TenantContext;
import com.backend.common.tenant.TenantExecutor;
import com.backend.common.util.ApresCommit;
import com.backend.integration.minio.StockageFichierService;
import com.backend.integration.n8n.NotificationN8nService;
import com.backend.modules.auth.security.UtilisateurPrincipal;
import com.backend.modules.demande.entity.Demande;
import com.backend.modules.demande.entity.StatutDemande;
import com.backend.modules.demande.repository.DemandeRepository;
import com.backend.modules.essai.entity.Essai;
import com.backend.modules.essai.entity.LigneEssai;
import com.backend.modules.essai.entity.StatutEssai;
import com.backend.modules.essai.repository.LigneEssaiRepository;
import com.backend.modules.plateforme.repository.LaboratoireRepository;
import com.backend.modules.planification.service.LigneTravailAssembleur;
import com.backend.modules.rapport.dto.RapportDto;
import com.backend.modules.rapport.dto.RapportTravailDto;
import com.backend.modules.rapport.entity.Rapport;
import com.backend.modules.rapport.entity.RapportLigne;
import com.backend.modules.rapport.entity.StatutRapport;
import com.backend.modules.rapport.repository.RapportLigneRepository;
import com.backend.modules.rapport.repository.RapportRepository;
import com.backend.modules.rapport.service.RapportPdfService.DonneesRapport;
import com.backend.modules.rapport.service.RapportPdfService.LigneRapport;
import com.backend.modules.satisfaction.entity.EnqueteSatisfaction;
import com.backend.modules.satisfaction.repository.EnqueteSatisfactionRepository;
import com.backend.modules.utilisateur.entity.Utilisateur;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import com.backend.modules.validation.entity.StatutValidation;
import com.backend.modules.validation.entity.Validation;
import com.backend.modules.validation.repository.ValidationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Rapports d'analyse : génération d'un projet à partir des résultats validés,
 * puis signature et libération par le responsable (PDF figé, empreinte SHA-256,
 * rapport visible du client et notification d'information.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RapportService {

    private final RapportRepository rapportRepository;
    private final RapportLigneRepository rapportLigneRepository;
    private final DemandeRepository demandeRepository;
    private final LigneEssaiRepository ligneEssaiRepository;
    private final ValidationRepository validationRepository;
    private final ProprieteClient proprieteClient;
    private final LigneTravailAssembleur assembleur;
    private final RapportPdfService rapportPdfService;
    private final StockageFichierService stockageFichierService;
    private final TenantExecutor tenantExecutor;
    private final LaboratoireRepository laboratoireRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final JournalAuditService journalAuditService;
    private final NotificationN8nService notificationN8nService;
    private final EnqueteSatisfactionRepository enqueteSatisfactionRepository;
    private final com.backend.modules.rapport.signature.SignatureNumeriqueService signatureNumeriqueService;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    private final com.backend.modules.rapport.signature.SignatureManuscriteService signatureManuscriteService;
    private final com.backend.modules.facturation.repository.FactureRepository factureRepository;
    private final com.backend.modules.notification.service.NotificationsLaboratoire notificationsLaboratoire;
    private final com.backend.modules.ia.synthese.SyntheseResultatsService syntheseResultatsService;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    @Transactional(readOnly = true)
    public RapportDto trouverParId(Long id) {
        if (!proprieteClient.clientConnecte()) {
            return toDto(charger(id));
        }
        Rapport rapport = rapportRepository.findById(id).orElseThrow(proprieteClient::introuvable);
        proprieteClient.exiger(rapport.getDemande());
        return toDto(rapport);
    }

    @Transactional(readOnly = true)
    public Page<RapportDto> listerParDemande(Long demandeId, Pageable pageable) {
        proprieteClient.exigerDemande(demandeId);
        return rapportRepository.findByDemande_Id(demandeId, pageable).map(this::toDto);
    }

    /**
     * Demandes prêtes au rapport (tous les résultats validés, en attente de signature) et demandes
     * terminées (rapport signé), avec leur dernier rapport, la dernière activité en haut.
     */
    @Transactional(readOnly = true)
    public List<RapportTravailDto> travail() {
        List<Demande> demandes = demandeRepository.findAvecClientParStatuts(statutsRapport()).stream()
                .filter(this::preteAuRapport)
                .toList();
        if (demandes.isEmpty()) {
            return List.of();
        }
        List<Long> ids = demandes.stream().map(Demande::getId).toList();
        Map<Long, Rapport> derniers = derniersRapports(ids);
        Map<Long, Long> analyses = new HashMap<>();
        for (Object[] ligne : ligneEssaiRepository.compterParDemande(ids, StatutEssai.NON_REALISABLE)) {
            analyses.put((Long) ligne[0], (Long) ligne[1]);
        }
        Set<Long> utilisateurs = new HashSet<>();
        demandes.forEach(d -> {
            if (d.getClient() != null && d.getClient().getUtilisateurId() != null) {
                utilisateurs.add(d.getClient().getUtilisateurId());
            }
        });
        derniers.values().forEach(r -> {
            if (r.getSignataireId() != null) utilisateurs.add(r.getSignataireId());
        });
        Map<Long, String> noms = assembleur.nomsUtilisateurs(utilisateurs);
        return demandes.stream()
                .map(d -> {
                    Rapport rapport = derniers.get(d.getId());
                    return new RapportTravailDto(
                            d.getId(),
                            d.getNumero(),
                            d.getTitre(),
                            nomClient(d, noms),
                            analyses.getOrDefault(d.getId(), 0L),
                            rapport == null ? null : rapport.getId(),
                            rapport == null ? null : rapport.getNumero(),
                            rapport == null ? null : enumOuNull(rapport.getStatut()),
                            rapport == null ? null : rapport.getDateEmission(),
                            rapport == null ? null : rapport.getDateSignature(),
                            rapport == null || rapport.getSignataireId() == null ? null : noms.get(rapport.getSignataireId()),
                            rapport == null || rapport.getVersion() == null ? null : rapport.getVersion().intValue(),
                            rapport == null ? null : rapport.getDateEnvoi());
                })
                .sorted(Comparator.comparing(RapportService::derniereActivite,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /** Rapports à signer, pour le tableau de suivi (sans charger les détails). */
    @Transactional(readOnly = true)
    public long compterAPreparer() {
        List<Long> ids = demandeRepository.findAvecClientParStatuts(statutsRapport()).stream()
                .filter(this::preteAuRapport)
                .map(Demande::getId)
                .toList();
        if (ids.isEmpty()) {
            return 0;
        }
        Map<Long, Rapport> derniers = derniersRapports(ids);
        return ids.stream().filter(id -> {
            Rapport rapport = derniers.get(id);
            return rapport == null
                    || StatutRapport.GENERE.name().equals(rapport.getStatut())
                    || StatutRapport.BROUILLON.name().equals(rapport.getStatut())
                    || StatutRapport.ARCHIVE.name().equals(rapport.getStatut());
        }).count();
    }

    /** Statuts où un rapport peut exister : en validation (à signer) ou terminée (signé). */
    private static List<String> statutsRapport() {
        List<String> statuts = new java.util.ArrayList<>(StatutDemande.TERMINEE.aliasesPersistés());
        statuts.addAll(StatutDemande.EN_VALIDATION.aliasesPersistés());
        return statuts;
    }

    /**
     * Une demande terminée a son rapport ; une demande en validation n'est prête au rapport que si
     * toutes ses analyses réalisables sont validées par le responsable.
     */
    private boolean preteAuRapport(Demande demande) {
        if (StatutDemande.depuis(demande.getStatut()) == StatutDemande.TERMINEE) {
            return true;
        }
        List<LigneEssai> lignes = ligneEssaiRepository.findByDemande_Id(demande.getId()).stream()
                .filter(l -> l.getStatut() != StatutEssai.NON_REALISABLE)
                .toList();
        if (lignes.isEmpty()) {
            return false;
        }
        Map<Long, String> etats = assembleur.etats(lignes.stream().map(LigneEssai::getId).toList());
        return lignes.stream().allMatch(l -> LigneTravailAssembleur.VALIDEE.equals(etats.get(l.getId())));
    }

    private Map<Long, Rapport> derniersRapports(Collection<Long> demandeIds) {
        Map<Long, Rapport> derniers = new HashMap<>();
        for (Rapport rapport : rapportRepository.findByDemande_IdInOrderByIdDesc(demandeIds)) {
            derniers.putIfAbsent(rapport.getDemande().getId(), rapport);
        }
        return derniers;
    }

    private static Instant derniereActivite(RapportTravailDto dto) {
        if (dto.dateSignature() != null) return dto.dateSignature();
        if (dto.dateEmission() != null) return dto.dateEmission();
        return null;
    }

    /**
     * Aperçu du rapport d'une demande terminée, avant signature (rien n'est enregistré).
     * Le PDF porte la mention « PROJET — non signé ».
     */
    @Transactional(readOnly = true)
    public byte[] apercuDemande(Long demandeId) {
        Demande demande = demandeTerminee(demandeId);
        List<LigneEssai> lignes = lignesValidees(demande);
        return rapportPdfService.generer(donnees(demande, lignes, "RAP-" + demande.getNumero(), 1, Instant.now(),
                laboratoireCourant(), null, null, true, null));
    }

    /**
     * Signe le rapport d'une demande en une seule action : le rapport est créé s'il n'existe pas,
     * le PDF est produit avec le cadre de signature, signé numériquement (PAdES), enregistré
     * et rendu visible au client, qui est notifié après commit.
     */
    @Transactional
    public RapportTravailDto signerDemande(Long demandeId, String motDePasse) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        confirmerIdentite(acteur, motDePasse);
        Demande demande = demandeTerminee(demandeId);
        List<LigneEssai> lignes = lignesValidees(demande);

        List<Rapport> existants = rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(demandeId));
        Rapport dernier = existants.isEmpty() ? null : existants.getFirst();
        Rapport rapport;
        if (dernier != null && (StatutRapport.GENERE.name().equals(dernier.getStatut())
                || StatutRapport.BROUILLON.name().equals(dernier.getStatut()))) {
            rapport = dernier;
        } else if (dernier != null && !StatutRapport.ARCHIVE.name().equals(dernier.getStatut())) {
            throw new BusinessRuleException("RAPPORT_DEJA_SIGNE", "Le rapport de cette demande est déjà signé. "
                    + "Pour le corriger, ouvrez une révision : une version corrigée sera émise.");
        } else {
            // Première version, ou version corrigée après une révision (même numéro, version suivante).
            int version = dernier == null ? 1 : (dernier.getVersion() == null ? 1 : dernier.getVersion()) + 1;
            rapport = rapportRepository.save(Rapport.builder()
                    .numero(dernier == null ? "RAP-" + demande.getNumero() : dernier.getNumero())
                    .version((short) version)
                    .remplaceId(dernier == null ? null : dernier.getId())
                    .demande(demande)
                    .statut(StatutRapport.GENERE.name())
                    .dateEmission(Instant.now())
                    .build());
            for (LigneEssai ligne : lignes) {
                rapportLigneRepository.save(RapportLigne.builder().rapport(rapport).ligneEssai(ligne).build());
            }
        }

        Instant maintenant = Instant.now();
        String schema = TenantContext.getCurrentTenant() == null ? "laboratoire" : TenantContext.getCurrentTenant();
        LaboratoireInfo labo = laboratoireCourant();
        DonneesRapport contenuSigne = donnees(rapport, labo, acteur.getNomComplet(), maintenant, false,
                signatureManuscriteService.lire(acteur.getId()).orElse(null), null);
        figer(rapport, contenuSigne.lignes());
        byte[] pdfNonSigne = rapportPdfService.generer(contenuSigne);
        com.backend.modules.rapport.signature.SignatureNumeriqueService.PdfSigne signe = signatureNumeriqueService.signer(
                pdfNonSigne, schema, labo.pdf().nom(), acteur.getNomComplet(), labo.ville(), maintenant);
        byte[] pdf = signe.contenu();
        String cle = "rapports/" + schema + "/" + rapport.getNumero() + "_v" + rapport.getVersion() + "_" + sha256(pdf) + ".pdf";
        try (InputStream contenu = new ByteArrayInputStream(pdf)) {
            stockageFichierService.televerser(cle, contenu, pdf.length, "application/pdf");
        } catch (IOException ex) {
            throw new BusinessRuleException("RAPPORT_STOCKAGE_ECHOUE", "Le PDF signé n'a pas pu être enregistré.");
        }
        rapport.setClePdf(cle);
        rapport.setSignataireId(acteur.getId());
        rapport.setDateSignature(maintenant);
        rapport.setStatut(StatutRapport.SIGNE.name());
        rapportRepository.save(rapport);
        journalAuditService.enregistrer("SIGNER_RAPPORT", "Rapport", rapport.getId(), acteur.getEmail(),
                null, "{\"numero\":\"" + rapport.getNumero() + "\",\"version\":" + rapport.getVersion() + ",\"statut\":\"SIGNE\"}",
                null, acteur.getLaboratoireId());
        // Synthèse IA des résultats (CDC M07) : générée après la signature, en arrière-plan, sans bloquer
        String schemaSynthese = TenantContext.getCurrentTenant();
        Long idDemande = demande.getId();
        if (schemaSynthese != null) {
            ApresCommit.executer(() -> syntheseResultatsService.genererEnArrierePlan(schemaSynthese, idDemande));
        }
        Map<Long, String> noms = assembleur.nomsUtilisateurs(List.of(acteur.getId()));
        return new RapportTravailDto(demande.getId(), demande.getNumero(), demande.getTitre(), nomClient(demande, noms),
                lignes.size(), rapport.getId(), rapport.getNumero(), StatutRapport.SIGNE, rapport.getDateEmission(), maintenant,
                acteur.getNomComplet());
    }

    /**
     * Envoie un rapport signé au client : le rapport passe à ENVOYE, la demande est clôturée,
     * le client est notifié via le webhook n8n après commit.
     */
    @Transactional
    public RapportTravailDto envoyerRapport(Long rapportId) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        Rapport rapport = charger(rapportId);
        if (!StatutRapport.SIGNE.name().equals(rapport.getStatut())) {
            throw new BusinessRuleException("RAPPORT_NON_SIGNE", "Seul un rapport signé peut être envoyé au client.");
        }
        Demande demande = rapport.getDemande();

        Instant maintenant = Instant.now();
        boolean versionCorrigee = rapport.getVersion() != null && rapport.getVersion() > 1;
        rapport.setStatut(StatutRapport.ENVOYE.name());
        rapport.setDateEnvoi(maintenant);
        rapportRepository.save(rapport);

        // Le rapport diffusé clôt la demande (CDC, table 2.3 : TERMINÉE).
        String statutAvant = demande.getStatut();
        demande.setStatut(StatutDemande.TERMINEE.name());
        demandeRepository.save(demande);
        journalAuditService.enregistrer("CHANGEMENT_STATUT_DEMANDE", "Demande", demande.getId(), acteur.getEmail(),
                "{\"statut\":\"" + statutAvant + "\"}", "{\"statut\":\"TERMINEE\"}",
                "Rapport " + rapport.getNumero() + " envoyé", acteur.getLaboratoireId());
        journalAuditService.enregistrer("ENVOYER_RAPPORT", "Rapport", rapport.getId(), acteur.getEmail(),
                null, "{\"numero\":\"" + rapport.getNumero() + "\",\"statut\":\"ENVOYE\"}",
                null, acteur.getLaboratoireId());

        Instant dateEnvoiEnquete = Instant.now();
        EnqueteSatisfaction enquete = enqueteSatisfactionRepository.findByDemande_Id(demande.getId())
                .orElseGet(() -> enqueteSatisfactionRepository.save(EnqueteSatisfaction.builder()
                        .code("ENQ-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase())
                        .dateEnvoi(dateEnvoiEnquete)
                        .dateReponse(null)
                        .relanceEnvoyee(false)
                        .demande(demande)
                        .build()));

        // Rapport diffusé mais facture pas encore réglée : l'accueil relance le client au guichet.
        java.math.BigDecimal resteDu = factureRepository.findByDemande_Id(demande.getId()).stream()
                .filter(f -> !"PAYEE".equals(f.getStatut()) && !"ANNULEE".equals(f.getStatut()))
                .map(f -> f.getMontantHt() == null ? java.math.BigDecimal.ZERO : f.getMontantHt())
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        if (resteDu.signum() > 0) {
            notificationsLaboratoire.notifierApresCommit(com.backend.modules.utilisateur.entity.RoleUtilisateur.ACCUEIL,
                    acteur.getLaboratoireId(), "RAPPORT_SIGNE_FACTURE_IMPAYEE",
                    "Rapport " + rapport.getNumero() + " envoyé, facture non réglée",
                    "La demande " + demande.getNumero() + " est terminée mais sa facture n'est pas entièrement payée.",
                    "/app/caisse");
        }

        Long clientId = demande.getClient() == null ? null : demande.getClient().getUtilisateurId();
        String numero = rapport.getNumero();
        notificationsLaboratoire.notifierUtilisateurApresCommit(clientId, "RAPPORT_DISPONIBLE",
                versionCorrigee ? "Version corrigée de votre rapport" : "Votre rapport est disponible",
                versionCorrigee
                        ? "La version " + rapport.getVersion() + " du rapport " + numero
                                + " remplace la précédente. Elle est disponible dans votre espace."
                        : "Le rapport " + numero + " est disponible dans votre espace.",
                "/app/rapports");
        String nomSchema = TenantContext.getCurrentTenant();
        String baseUrl = frontendUrl.replaceAll("/$", "");
        Long laboratoireId = acteur.getLaboratoireId();
        Map<String, Object> champsRapport = new HashMap<>();
        champsRapport.put("rapportId", rapport.getId());
        champsRapport.put("rapportNumero", numero);
        champsRapport.put("demandeId", demande.getId());
        champsRapport.put("demandeReference", demande.getNumero());
        champsRapport.put("laboratoireId", laboratoireId);
        champsRapport.put("lienRapport", baseUrl + "/app/rapports");
        Map<String, Object> champsEnquete = new HashMap<>();
        champsEnquete.put("demandeId", demande.getId());
        champsEnquete.put("demandeReference", demande.getNumero());
        champsEnquete.put("laboratoireId", laboratoireId);
        champsEnquete.put("enqueteId", enquete.getId());
        champsEnquete.put("lienEnquete", baseUrl + "/app/enquetes/" + laboratoireId + "/" + enquete.getId());
        notificationN8nService.notifierClientApresCommit("rapport-signe", nomSchema, clientId, champsRapport);
        if (!versionCorrigee) {
            // L'enquête de satisfaction n'est proposée qu'une fois, à la première diffusion.
            notificationN8nService.notifierClientApresCommit("demande-terminee", nomSchema, clientId, champsEnquete);
        }
        Map<Long, String> noms = assembleur.nomsUtilisateurs(
                clientId == null ? List.of(acteur.getId()) : List.of(acteur.getId(), clientId));
        return new RapportTravailDto(demande.getId(), demande.getNumero(), demande.getTitre(), nomClient(demande, noms),
                0, rapport.getId(), numero, StatutRapport.ENVOYE, rapport.getDateEmission(), maintenant,
                acteur.getNomComplet());
    }

    /**
     * Republie l'événement « rapport disponible » d'un rapport déjà envoyé (CDC M07 :
     * renvoi sécurisé). Le PDF n'est jamais joint : le lien mène au portail, derrière la connexion.
     */
    @Transactional(readOnly = true)
    public void renvoyerAuClient(Long rapportId) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        Rapport rapport = charger(rapportId);
        if (!StatutRapport.ENVOYE.name().equals(rapport.getStatut())) {
            throw new BusinessRuleException("RAPPORT_NON_SIGNE", "Seul un rapport signé peut être renvoyé au client.");
        }
        Demande demande = rapport.getDemande();
        Long clientId = demande.getClient() == null ? null : demande.getClient().getUtilisateurId();
        String nomSchema = TenantContext.getCurrentTenant();
        Map<String, Object> champs = new HashMap<>();
        champs.put("rapportId", rapport.getId());
        champs.put("rapportNumero", rapport.getNumero());
        champs.put("demandeId", demande.getId());
        champs.put("demandeReference", demande.getNumero());
        champs.put("laboratoireId", acteur.getLaboratoireId());
        champs.put("lienRapport", frontendUrl.replaceAll("/$", "") + "/app/rapports");
        notificationN8nService.notifierClientApresCommit("rapport-signe", nomSchema, clientId, champs);
        journalAuditService.enregistrer("RENVOYER_RAPPORT", "Rapport", rapport.getId(), acteur.getEmail(), null,
                "{\"numero\":\"" + rapport.getNumero() + "\",\"canal\":\"N8N\"}",
                null, acteur.getLaboratoireId());
    }

    private Demande demandeTerminee(Long demandeId) {
        Demande demande = demandeRepository.findById(demandeId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", demandeId));
        if (!preteAuRapport(demande)) {
            throw new BusinessRuleException("DEMANDE_NON_TERMINEE",
                    "Le rapport ne peut être signé qu'une fois tous les résultats validés.");
        }
        return demande;
    }

    /**
     * PDF signé conservé. Un rapport signé sans fichier enregistré (données de démonstration,
     * rapports antérieurs à la signature PDF) est recomposé à partir de son signataire
     * et de sa date de signature.
     */
    @Transactional(readOnly = true)
    public FichierRapport telecharger(Long rapportId) {
        Rapport rapport = charger(rapportId);
        String nom = nomFichier(rapport);
        if (StringUtils.hasText(rapport.getClePdf())) {
            try (InputStream contenu = stockageFichierService.telecharger(rapport.getClePdf())) {
                return new FichierRapport(nom, contenu.readAllBytes());
            } catch (BusinessRuleException | IOException ex) {
                log.warn("PDF stocké indisponible pour {}, recomposition : {}", rapport.getNumero(), ex.getMessage());
            }
        }
        if (StatutRapport.GENERE.name().equals(rapport.getStatut())
                || StatutRapport.BROUILLON.name().equals(rapport.getStatut())) {
            throw new BusinessRuleException("RAPPORT_NON_SIGNE", "Ce rapport n'est pas encore signé.");
        }
        String signataire = rapport.getSignataireId() == null ? null
                : assembleur.nomsUtilisateurs(List.of(rapport.getSignataireId())).get(rapport.getSignataireId());
        Instant dateSignature = rapport.getDateSignature() != null ? rapport.getDateSignature() : rapport.getDateEmission();
        return new FichierRapport(nom, rapportPdfService.generer(
                donnees(rapport, laboratoireCourant(), signataire,
                        dateSignature == null ? Instant.now() : dateSignature, false,
                        signatureManuscriteService.lire(rapport.getSignataireId()).orElse(null),
                        MENTION_COPIE_RECOMPOSEE)));
    }

    public record FichierRapport(String nom, byte[] contenu) {
    }

    /** Analyse figurant dans un rapport, proposée à la correction lors d'une révision. */
    public record AnalyseRapport(Long ligneEssaiId, String essai, String resultat, String unite) {
    }

    @Transactional(readOnly = true)
    public List<AnalyseRapport> analysesDuRapport(Long rapportId) {
        charger(rapportId);
        return rapportLigneRepository.findByRapport_Id(rapportId).stream()
                .sorted(Comparator.comparing(rl -> rl.getLigneEssai().getId()))
                .map(rl -> {
                    LigneEssai l = rl.getLigneEssai();
                    Essai essai = l.getEssai();
                    return new AnalyseRapport(l.getId(),
                            rl.getEssai() != null ? rl.getEssai() : essai == null ? l.getCode() : essai.getDesignation(),
                            rl.getEssai() != null ? rl.getResultat() : l.getValeur(),
                            rl.getEssai() != null ? rl.getUnite() : essai == null ? null : essai.getUnite());
                })
                .toList();
    }

    /**
     * Ouvre la révision d'un rapport signé ou envoyé (version corrigée). La version actuelle passe
     * ARCHIVE avec le motif ; les analyses à corriger repartent chez le technicien (comme un retour
     * du responsable). La signature suivante émet la version N+1, qui annule et remplace celle-ci.
     * Sans analyse à corriger (erreur d'identité, de prélèvement…), la version corrigée peut être
     * signée aussitôt.
     */
    @Transactional
    public void reviser(Long rapportId, String motif, List<Long> lignesACorriger) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        Rapport rapport = charger(rapportId);
        Demande demande = rapport.getDemande();
        demandeRepository.findByIdForUpdate(demande.getId());
        Rapport dernier = rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(demande.getId())).getFirst();
        if (!dernier.getId().equals(rapport.getId())) {
            throw new BusinessRuleException("RAPPORT_REMPLACE", "Ce rapport a déjà été remplacé par une version plus récente.");
        }
        boolean envoye = StatutRapport.ENVOYE.name().equals(rapport.getStatut());
        if (!envoye && !StatutRapport.SIGNE.name().equals(rapport.getStatut())) {
            throw new BusinessRuleException("RAPPORT_NON_SIGNE", "Seul un rapport signé ou envoyé peut être révisé.");
        }
        String motifPropre = motif == null ? "" : motif.trim();
        if (motifPropre.length() < 5) {
            throw new BusinessRuleException("MOTIF_OBLIGATOIRE", "Indiquez le motif de la correction (5 caractères au moins).");
        }
        List<Long> aCorriger = lignesACorriger == null ? List.of() : lignesACorriger.stream().distinct().toList();
        Map<Long, LigneEssai> duRapport = rapportLigneRepository.findByRapport_Id(rapport.getId()).stream()
                .map(RapportLigne::getLigneEssai)
                .collect(Collectors.toMap(LigneEssai::getId, l -> l));
        for (Long ligneId : aCorriger) {
            if (!duRapport.containsKey(ligneId)) {
                throw new BusinessRuleException("ANALYSE_HORS_RAPPORT", "L'analyse " + ligneId + " ne figure pas dans ce rapport.");
            }
        }

        Instant maintenant = Instant.now();
        if (envoye && rapport.getDateEnvoi() == null) {
            // Rapport envoyé avant l'enregistrement de la date d'envoi : la signature en tient lieu.
            rapport.setDateEnvoi(rapport.getDateSignature() != null ? rapport.getDateSignature() : rapport.getDateEmission());
        }
        String statutRapportAvant = rapport.getStatut();
        rapport.setStatut(StatutRapport.ARCHIVE.name());
        rapport.setMotifRevision(motifPropre.length() > 500 ? motifPropre.substring(0, 500) : motifPropre);
        rapportRepository.save(rapport);

        for (Long ligneId : aCorriger) {
            LigneEssai ligne = duRapport.get(ligneId);
            validationRepository.save(com.backend.modules.validation.entity.Validation.builder()
                    .code("VAL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                    .niveau(2)
                    .decision(StatutValidation.REVISION_DEMANDEE.name())
                    .motif("Correction du rapport " + rapport.getNumero() + " : " + motifPropre)
                    .dateValidation(maintenant)
                    .ligneEssai(ligne)
                    .validateurId(acteur.getId())
                    .build());
            ligne.setStatut(StatutEssai.EN_COURS);
            ligne.setDateFin(null);
            ligneEssaiRepository.save(ligne);
            String analyse = ligne.getEssai() == null ? ligne.getCode() : ligne.getEssai().getDesignation();
            notificationsLaboratoire.notifierUtilisateurApresCommit(ligne.getTechnicienId(), "RESULTAT_A_CORRIGER",
                    "Résultat à corriger : " + demande.getNumero(),
                    analyse + " — correction du rapport " + rapport.getNumero() + " : " + motifPropre,
                    "/app/essais/" + ligne.getId());
        }

        String statutDemandeAvant = demande.getStatut();
        String statutDemande = aCorriger.isEmpty() ? StatutDemande.EN_VALIDATION.name() : StatutDemande.EN_COURS.name();
        demande.setStatut(statutDemande);
        demandeRepository.save(demande);
        journalAuditService.enregistrer("REVISION_RAPPORT", "Rapport", rapport.getId(), acteur.getEmail(),
                "{\"statut\":\"" + statutRapportAvant + "\",\"version\":" + rapport.getVersion() + "}",
                "{\"statut\":\"ARCHIVE\",\"analysesACorriger\":" + aCorriger.size() + "}",
                motifPropre, acteur.getLaboratoireId());
        journalAuditService.enregistrer("CHANGEMENT_STATUT_DEMANDE", "Demande", demande.getId(), acteur.getEmail(),
                com.backend.common.audit.StatutAudit.json(statutDemandeAvant),
                com.backend.common.audit.StatutAudit.json(statutDemande),
                "Révision du rapport " + rapport.getNumero(), acteur.getLaboratoireId());
    }

    /**
     * Remise du rapport au patient au guichet (patient sans compte client : il ne le reçoit pas dans
     * un espace en ligne). Le rapport doit être envoyé (libéré) et la facture réglée.
     */
    @Transactional
    public void remettreAuPatient(Long demandeId, String remisA) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        Rapport rapport = rapportARemettre(demandeId);
        if (rapport.getDateRemise() != null) {
            throw new BusinessRuleException("RAPPORT_DEJA_REMIS", "Ce rapport a déjà été remis au patient.");
        }
        String destinataire = StringUtils.hasText(remisA) ? remisA.trim() : "Patient";
        rapport.setDateRemise(Instant.now());
        rapport.setRemisPar(acteur.getId());
        rapport.setRemisA(destinataire.length() > 150 ? destinataire.substring(0, 150) : destinataire);
        rapportRepository.save(rapport);
        journalAuditService.enregistrer("REMISE_RAPPORT", "Rapport", rapport.getId(), acteur.getEmail(), null,
                "{\"numero\":\"" + rapport.getNumero() + "\",\"version\":" + rapport.getVersion() + "}",
                "Remis à : " + rapport.getRemisA(), acteur.getLaboratoireId());
    }

    /** PDF du rapport à imprimer pour le patient (mêmes conditions que la remise). */
    @Transactional(readOnly = true)
    public FichierRapport telechargerPourRemise(Long demandeId) {
        return telecharger(rapportARemettre(demandeId).getId());
    }

    private Rapport rapportARemettre(Long demandeId) {
        Demande demande = demandeRepository.findById(demandeId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", demandeId));
        if (demande.getClient() != null) {
            throw new BusinessRuleException("REMISE_INUTILE",
                    "Le client consulte et télécharge ce rapport depuis son espace en ligne.");
        }
        Rapport rapport = rapportRepository.findByDemande_IdInOrderByIdDesc(List.of(demandeId)).stream()
                .findFirst()
                .filter(r -> StatutRapport.ENVOYE.name().equals(r.getStatut()))
                .orElseThrow(() -> new BusinessRuleException("RAPPORT_NON_DISPONIBLE",
                        "Le rapport de cette demande n'est pas encore libéré par le responsable."));
        java.math.BigDecimal reste = java.math.BigDecimal.ZERO;
        for (com.backend.modules.facturation.entity.Facture facture : factureRepository.findByDemande_Id(demandeId)) {
            if ("ANNULEE".equals(facture.getStatut())) {
                continue;
            }
            java.math.BigDecimal du = facture.getMontantHt() == null ? java.math.BigDecimal.ZERO : facture.getMontantHt();
            reste = reste.add(du.subtract(factureRepository.montantPaye(facture.getId())).max(java.math.BigDecimal.ZERO));
        }
        if (reste.signum() > 0) {
            throw new BusinessRuleException("FACTURE_NON_REGLEE", "Le rapport est remis une fois la facture réglée (reste "
                    + reste.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + " MAD).");
        }
        return rapport;
    }

    // -------------------------------------------------------------------------

    private List<LigneEssai> lignesValidees(Demande demande) {
        List<LigneEssai> lignes = ligneEssaiRepository.findByDemande_Id(demande.getId()).stream()
                .filter(l -> l.getStatut() != StatutEssai.NON_REALISABLE)
                .toList();
        Map<Long, String> etats = assembleur.etats(lignes.stream().map(LigneEssai::getId).toList());
        List<LigneEssai> nonValidees = lignes.stream()
                .filter(l -> !LigneTravailAssembleur.VALIDEE.equals(etats.get(l.getId())))
                .toList();
        if (lignes.isEmpty() || !nonValidees.isEmpty()) {
            throw new BusinessRuleException("RESULTATS_NON_VALIDES",
                    "Toutes les analyses doivent être validées par le responsable avant de signer le rapport.");
        }
        return lignes;
    }

    private record LaboratoireInfo(RapportPdfService.Laboratoire pdf, String code, String ville) {
    }

    private LaboratoireInfo laboratoireCourant() {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        return tenantExecutor.inCentral(() -> laboratoireRepository
                .findById(acteur.getLaboratoireId())
                .map(l -> new LaboratoireInfo(new RapportPdfService.Laboratoire(
                        l.getRaisonSociale(),
                        joindre(", ", l.getAdresse(), joindre(" ", l.getCodePostal(), l.getVille())),
                        joindre(" · ", l.getTelephone(), l.getEmail()),
                        l.getIce()), l.getCode(), l.getVille()))
                .orElse(new LaboratoireInfo(new RapportPdfService.Laboratoire("Laboratoire", null, null, null),
                        "laboratoire", null)));
    }

    /** La signature exige le mot de passe du responsable : preuve qu'il signe lui-même. */
    private void confirmerIdentite(UtilisateurPrincipal acteur, String motDePasse) {
        if (!StringUtils.hasText(motDePasse)) {
            throw new BusinessRuleException("CONFIRMATION_REQUISE", "Saisissez votre mot de passe pour signer.");
        }
        String hash = tenantExecutor.inCentral(() -> utilisateurRepository.findById(acteur.getId())
                .map(Utilisateur::getMotDePasseHash).orElse(null));
        if (hash == null || !passwordEncoder.matches(motDePasse, hash)) {
            log.warn("Signature refusée : mot de passe incorrect pour userId={}", acteur.getId());
            throw new BusinessRuleException("CONFIRMATION_INCORRECTE", "Mot de passe incorrect : rapport non signé.");
        }
    }

    static final String MENTION_COPIE_RECOMPOSEE = "COPIE RECOMPOSÉE — le PDF signé de ce rapport n'est pas "
            + "conservé : cette copie est reconstituée à partir des données enregistrées, sans signature électronique.";

    private DonneesRapport donnees(Rapport rapport, LaboratoireInfo laboratoire, String signataire,
                                   Instant dateSignature, boolean projet, byte[] imageSignature, String mention) {
        List<RapportLigne> liens = rapportLigneRepository.findByRapport_Id(rapport.getId()).stream()
                .sorted(Comparator.comparing(rl -> rl.getLigneEssai().getId()))
                .toList();
        List<LigneEssai> lignes = liens.stream().map(RapportLigne::getLigneEssai).toList();
        // Contenu figé à la signature : il fait foi, même si le catalogue a changé depuis.
        List<LigneRapport> figees = !liens.isEmpty() && liens.stream().allMatch(rl -> rl.getEssai() != null)
                ? liens.stream().map(rl -> new LigneRapport(rl.getEssai(), rl.getMethode(), rl.getResultat(),
                        rl.getUnite(), rl.getReference(), rl.getConformite(), rl.getValidePar())).toList()
                : null;
        String mentions = joindreMentions(mentionVersion(rapport), mention);
        return donnees(rapport.getDemande(), lignes, rapport.getNumero(),
                rapport.getVersion() == null ? 1 : rapport.getVersion(), rapport.getDateEmission(),
                laboratoire, signataire, dateSignature, projet, imageSignature, figees, mentions);
    }

    private DonneesRapport donnees(Demande demande, List<LigneEssai> lignesNonTriees, String numero, int version,
                                   Instant dateEmission, LaboratoireInfo laboratoire, String signataire,
                                   Instant dateSignature, boolean projet, byte[] imageSignature) {
        return donnees(demande, lignesNonTriees, numero, version, dateEmission, laboratoire, signataire,
                dateSignature, projet, imageSignature, null, null);
    }

    /** « Version corrigée — annule et remplace la version N » pour une version issue d'une révision. */
    private String mentionVersion(Rapport rapport) {
        if (rapport.getRemplaceId() == null) {
            return null;
        }
        return rapportRepository.findById(rapport.getRemplaceId())
                .map(precedente -> "VERSION CORRIGÉE — annule et remplace la version "
                        + (precedente.getVersion() == null ? 1 : precedente.getVersion())
                        + (precedente.getDateSignature() == null ? ""
                                : " signée le " + DATE_MENTION.format(precedente.getDateSignature()))
                        + (StringUtils.hasText(precedente.getMotifRevision())
                                ? ". Motif : " + precedente.getMotifRevision() : "")
                        + ".")
                .orElse("VERSION CORRIGÉE — annule et remplace la version précédente.");
    }

    private static final java.time.format.DateTimeFormatter DATE_MENTION = java.time.format.DateTimeFormatter
            .ofPattern("dd/MM/yyyy").withZone(java.time.ZoneId.of("Africa/Casablanca"));

    private static String joindreMentions(String... mentions) {
        String texte = java.util.Arrays.stream(mentions).filter(StringUtils::hasText)
                .collect(Collectors.joining("\n"));
        return texte.isEmpty() ? null : texte;
    }

    /** Fige dans les lignes du rapport le contenu imprimé au moment de la signature. */
    private void figer(Rapport rapport, List<LigneRapport> imprimees) {
        List<RapportLigne> liens = rapportLigneRepository.findByRapport_Id(rapport.getId()).stream()
                .sorted(Comparator.comparing(rl -> rl.getLigneEssai().getId()))
                .toList();
        if (liens.size() != imprimees.size()) {
            log.warn("Rapport {} : {} lignes liées pour {} imprimées, contenu non figé", rapport.getNumero(),
                    liens.size(), imprimees.size());
            return;
        }
        for (int i = 0; i < liens.size(); i++) {
            RapportLigne lien = liens.get(i);
            LigneRapport ligne = imprimees.get(i);
            lien.setEssai(tronquer(ligne.essai(), 255));
            lien.setMethode(tronquer(ligne.methode(), 255));
            lien.setResultat(tronquer(ligne.resultat(), 255));
            lien.setUnite(tronquer(ligne.unite(), 50));
            lien.setReference(tronquer(ligne.reference(), 100));
            lien.setConformite(tronquer(ligne.conformite(), 30));
            lien.setValidePar(tronquer(ligne.validePar(), 150));
        }
        rapportLigneRepository.saveAll(liens);
    }

    private static String tronquer(String valeur, int max) {
        return valeur == null || valeur.length() <= max ? valeur : valeur.substring(0, max);
    }

    /** RAP-….pdf, suffixé de la version à partir de la version 2. */
    static String nomFichier(Rapport rapport) {
        return rapport.getNumero() + (rapport.getVersion() != null && rapport.getVersion() > 1
                ? "_v" + rapport.getVersion() : "") + ".pdf";
    }

    private DonneesRapport donnees(Demande demande, List<LigneEssai> lignesNonTriees, String numero, int version,
                                   Instant dateEmission, LaboratoireInfo laboratoire, String signataire,
                                   Instant dateSignature, boolean projet, byte[] imageSignature,
                                   List<LigneRapport> figees, String mention) {
        RapportPdfService.Laboratoire labo = laboratoire.pdf();
        List<LigneEssai> lignes = lignesNonTriees.stream()
                .sorted(Comparator.comparing(LigneEssai::getId))
                .toList();
        Map<Long, Validation> decisions = new HashMap<>();
        assembleur.historiques(lignes.stream().map(LigneEssai::getId).toList()).forEach((ligneId, historique) ->
                historique.stream()
                        .filter(v -> v.getNiveau() != null && v.getNiveau() >= 2
                                && StatutValidation.VALIDEE.name().equals(v.getDecision()))
                        .reduce((a, b) -> b)
                        .ifPresent(v -> decisions.put(ligneId, v)));
        Set<Long> utilisateurs = decisions.values().stream().map(Validation::getValidateurId).collect(Collectors.toSet());
        if (demande.getClient() != null && demande.getClient().getUtilisateurId() != null) {
            utilisateurs.add(demande.getClient().getUtilisateurId());
        }
        Map<Long, String> noms = assembleur.nomsUtilisateurs(utilisateurs);
        List<LigneRapport> lignesRapport = figees != null ? figees : lignes.stream().map(ligne -> {
            Essai essai = ligne.getEssai();
            Validation decision = decisions.get(ligne.getId());
            return new LigneRapport(
                    essai == null ? ligne.getCode() : essai.getDesignation(),
                    essai == null ? null : essai.getMethode(),
                    ligne.getValeur(),
                    essai == null ? null : essai.getUnite(),
                    essai == null ? null : reference(essai.getLimiteMin(), essai.getLimiteMax()),
                    ligne.getConformite() == null ? "—" : (ligne.getConformite() ? "Conforme" : "Non conforme"),
                    decision == null ? null : noms.get(decision.getValidateurId()));
        }).toList();
        List<RapportPdfService.AnalyseNonRealisee> nonRealisees = ligneEssaiRepository.findByDemande_Id(demande.getId())
                .stream()
                .filter(l -> l.getStatut() == StatutEssai.NON_REALISABLE)
                .sorted(Comparator.comparing(LigneEssai::getId))
                .map(l -> new RapportPdfService.AnalyseNonRealisee(
                        l.getEssai() == null ? l.getCode() : l.getEssai().getDesignation(),
                        StringUtils.hasText(l.getMotif()) ? l.getMotif() : "Non précisé"))
                .toList();
        return new DonneesRapport(labo, numero, version,
                demande.getNumero(), demande.getTitre(), nomClient(demande, noms),
                dateEmission, lignesRapport, signataire, dateSignature, projet, imageSignature, nonRealisees,
                patient(demande), echantillons(lignes), mention);
    }

    /** Identité du patient de la demande (patient sur place ou patient d'une clinique). */
    private static RapportPdfService.PatientRapport patient(Demande demande) {
        com.backend.modules.patient.entity.Patient p = demande.getPatient();
        if (p == null) {
            return null;
        }
        String nom = ((p.getNom() == null ? "" : p.getNom().toUpperCase(java.util.Locale.ROOT)) + " "
                + (p.getPrenom() == null ? "" : p.getPrenom())).trim();
        return new RapportPdfService.PatientRapport(p.getCode(), nom, p.getDateNaissance(), p.getSexe());
    }

    /** Échantillons dont proviennent les résultats du rapport, dans l'ordre de réception. */
    private static List<RapportPdfService.EchantillonRapport> echantillons(List<LigneEssai> lignes) {
        Map<Long, com.backend.modules.echantillon.entity.Echantillon> parId = new java.util.LinkedHashMap<>();
        for (LigneEssai ligne : lignes) {
            if (ligne.getEchantillon() != null && ligne.getEchantillon().getId() != null) {
                parId.putIfAbsent(ligne.getEchantillon().getId(), ligne.getEchantillon());
            }
        }
        return parId.values().stream()
                .sorted(Comparator.comparing(e -> e.getDateReception() == null ? Instant.EPOCH : e.getDateReception()))
                .map(e -> new RapportPdfService.EchantillonRapport(e.getReference(), e.getNature(), e.getDateReception(),
                        e.getConformite() == null ? null
                                : e.getConformite()
                                        ? (StringUtils.hasText(e.getEtatConservationConstate())
                                                ? "Conforme — " + e.getEtatConservationConstate() : "Conforme")
                                        : "Non conforme"))
                .toList();
    }

    private static String reference(BigDecimal min, BigDecimal max) {
        if (min == null && max == null) return null;
        if (min == null) return "≤ " + max.stripTrailingZeros().toPlainString();
        if (max == null) return "≥ " + min.stripTrailingZeros().toPlainString();
        return min.stripTrailingZeros().toPlainString() + " – " + max.stripTrailingZeros().toPlainString();
    }

    private static String nomClient(Demande demande, Map<Long, String> noms) {
        if (demande.getClient() == null) {
            return null;
        }
        if (StringUtils.hasText(demande.getClient().getRaisonSociale())) {
            return demande.getClient().getRaisonSociale();
        }
        return noms.get(demande.getClient().getUtilisateurId());
    }

    private static String sha256(byte[] contenu) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenu));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 non disponible", ex);
        }
    }

    private static String joindre(String separateur, String... valeurs) {
        String resultat = Arrays.stream(valeurs).filter(StringUtils::hasText).collect(Collectors.joining(separateur));
        return resultat.isEmpty() ? null : resultat;
    }

    private Rapport charger(Long id) {
        return rapportRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rapport", "id", id));
    }

    private static StatutRapport enumOuNull(String valeur) {
        if (valeur == null) {
            return null;
        }
        try {
            return StatutRapport.valueOf(valeur);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private RapportDto toDto(Rapport rapport) {
        return RapportDto.builder()
                .id(rapport.getId())
                .reference(rapport.getNumero())
                .demandeId(rapport.getDemande() == null ? null : rapport.getDemande().getId())
                .statut(enumOuNull(rapport.getStatut()))
                .fichierUrl(rapport.getClePdf())
                .signataireId(rapport.getSignataireId())
                .dateGeneration(rapport.getDateEmission())
                .dateEnvoi("ENVOYE".equals(rapport.getStatut()) || "ARCHIVE".equals(rapport.getStatut()) ? rapport.getDateSignature() : null)
                .build();
    }
}
