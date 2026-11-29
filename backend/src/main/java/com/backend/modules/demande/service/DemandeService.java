package com.backend.modules.demande.service;

import com.backend.common.audit.JournalAudit;
import com.backend.common.audit.JournalAuditRepository;
import com.backend.common.audit.JournalAuditService;
import com.backend.common.exception.BusinessRuleException;
import com.backend.common.exception.ResourceNotFoundException;
import com.backend.common.exception.UnauthorizedTenantException;
import com.backend.common.security.SecurityUtils;
import com.backend.common.tenant.TenantContext;
import com.backend.common.tenant.TenantExecutor;
import com.backend.modules.auth.security.UtilisateurPrincipal;
import com.backend.modules.utilisateur.entity.RoleUtilisateur;
import com.backend.modules.client.entity.Client;
import com.backend.modules.client.entity.ClientLaboratoire;
import com.backend.modules.client.repository.ClientLaboratoireRepository;
import com.backend.modules.client.repository.ClientRepository;
import com.backend.modules.client.service.ClientService;
import com.backend.common.dto.PageResponse;
import com.backend.modules.demande.dto.AnalyseDemandeeDto;
import com.backend.modules.demande.dto.ClientDemandeDto;
import com.backend.modules.demande.dto.DemandeDto;
import com.backend.modules.demande.dto.DemandeDetailClientDto;
import com.backend.modules.demande.dto.DemandeLaboratoireDto;
import com.backend.modules.demande.dto.DemandeResumeDto;
import com.backend.modules.demande.dto.DocumentDemandeDto;
import com.backend.modules.demande.dto.EchantillonClientDto;
import com.backend.modules.demande.dto.EchantillonDemandeDto;
import com.backend.modules.demande.dto.HistoriqueEntreeDto;
import com.backend.modules.demande.dto.IndicateursDemandesDto;
import com.backend.modules.demande.dto.LigneEssaiClientDto;
import com.backend.modules.demande.dto.PatientDemandeDto;
import com.backend.modules.demande.entity.Demande;
import com.backend.modules.demande.entity.PieceJointe;
import com.backend.modules.demande.entity.StatutDemande;
import com.backend.modules.demande.repository.DemandeRepository;
import com.backend.modules.demande.repository.PieceJointeRepository;
import com.backend.modules.echantillon.entity.Echantillon;
import com.backend.modules.echantillon.repository.EchantillonRepository;
import com.backend.modules.essai.entity.Essai;
import com.backend.modules.essai.entity.LigneEssai;
import com.backend.modules.essai.repository.EssaiRepository;
import com.backend.modules.essai.repository.LigneEssaiRepository;
import com.backend.modules.facturation.service.FacturationAdminService;
import com.backend.modules.panier.entity.LignePanier;
import com.backend.modules.panier.entity.Panier;
import com.backend.modules.panier.repository.LignePanierRepository;
import com.backend.modules.panier.repository.PanierRepository;
import com.backend.modules.patient.entity.Patient;
import com.backend.modules.plateforme.entity.Laboratoire;
import com.backend.modules.plateforme.repository.LaboratoireRepository;
import com.backend.modules.utilisateur.entity.Utilisateur;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class DemandeService {

    private final DemandeRepository demandeRepository;
    private final ClientRepository clientRepository;
    private final ClientService clientService;
    private final ClientLaboratoireRepository clientLaboratoireRepository;
    private final TenantExecutor tenantExecutor;
    private final LigneEssaiRepository ligneEssaiRepository;
    private final PieceJointeRepository pieceJointeRepository;
    private final EchantillonRepository echantillonRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final PanierRepository panierRepository;
    private final LignePanierRepository lignePanierRepository;
    private final LaboratoireRepository laboratoireRepository;
    private final EssaiRepository essaiRepository;
    private final JournalAuditService journalAuditService;
    private final JournalAuditRepository journalAuditRepository;
    private final FacturationAdminService facturationAdminService;
    private final com.backend.modules.facturation.service.AnnulationFactures annulationFactures;
    private final com.backend.integration.sendgrid.EmailService emailService;
    private final com.backend.modules.notification.service.NotificationsLaboratoire notificationsLaboratoire;
    private final com.backend.integration.n8n.NotificationN8nService notificationN8nService;
    private final com.backend.integration.n8n.NotificationEventPublisher n8nPublisher;
    private final com.backend.modules.essai.repository.ExigenceEchantillonRepository exigenceEchantillonRepository;

    @org.springframework.beans.factory.annotation.Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;
    private final com.backend.integration.minio.StockageFichierService stockageFichierService;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private static final String STATUT_LABORATOIRE_ACTIF = "ACTIF";
    private static final int MOTIF_MIN = 5;
    private static final int MOTIF_MAX = 2000;
    private static final int PAGE_SIZE_MAX = 50;
    private static final int MAX_ESSAIS_NUMERO = 3;
    private static final DateTimeFormatter FORMAT_PREFIXE = DateTimeFormatter.ofPattern("yyyyMM");

    // ------------------------------------------------------------------
    // Endpoints client : création, annulation, détail
    // ------------------------------------------------------------------

    /**
     * Crée une demande depuis le panier central du client pour le laboratoire cible.
     *
     * <p>La demande et toutes ses lignes sont créées dans un même {@code inTenant}.
     * En cas de conflit sur le numéro ({@code uk_demande_numero}), jusqu'à 3 essais
     * sont effectués, chacun dans une nouvelle transaction.
     */
    public DemandeDetailClientDto creerDepuisPanier(Long utilisateurId, Long laboratoireId,
                                                    String titre, String objectif,
                                                    java.util.List<com.backend.modules.demande.dto.CreerDemandeRequest.PieceJointeRequest> piecesJointes) {
        Laboratoire labo = exigerLaboratoireActif(laboratoireId);
        String nomSchema = labo.getNomSchema();

        // Validation des pièces jointes : max 2
        if (piecesJointes != null && piecesJointes.size() > 2) {
            throw new BusinessRuleException("PIECES_JOINTES_MAX", "Maximum 2 pièces jointes autorisées.");
        }

        List<Long> essaiIds = tenantExecutor.inCentral(() -> {
            Optional<Panier> panierOpt = panierRepository
                    .findByUtilisateurIdAndLaboratoireId(utilisateurId, laboratoireId);
            if (panierOpt.isEmpty()) {
                return List.<Long>of();
            }
            return lignePanierRepository.findByPanierId(panierOpt.get().getId())
                    .stream()
                    .map(LignePanier::getEssaiId)
                    .toList();
        });

        if (essaiIds.isEmpty()) {
            throw new BusinessRuleException("PANIER_VIDE", "Le panier est vide.");
        }

        Map<Long, Essai> essaisValides = essaisDisponibles(nomSchema, essaiIds);
        Client fiche = clientService.assurerFicheLocale(utilisateurId, nomSchema);
        Demande demande = enregistrerNouvelleDemande(nomSchema, fiche.getId(), essaiIds, essaisValides,
                titre, objectif, null);

        // Ajout des pièces jointes
        if (piecesJointes != null && !piecesJointes.isEmpty()) {
            final Long demandeIdPourPieces = demande.getId();
            tenantExecutor.inTenant(nomSchema, () -> {
                Demande d = charger(demandeIdPourPieces);
                for (var piece : piecesJointes) {
                    String uuid = java.util.UUID.randomUUID().toString();
                    String code = uuid.substring(0, Math.min(50, uuid.length()));
                    String cleObjet = "pieces-jointes/" + nomSchema + "/" + code;
                    byte[] contenu = java.util.Base64.getDecoder().decode(piece.getContenu());
                    stockageFichierService.televerser(cleObjet,
                            new java.io.ByteArrayInputStream(contenu), contenu.length, piece.getTypeMime());
                    PieceJointe pj = PieceJointe.builder()
                            .code(code)
                            .nomFichier(piece.getNomFichier())
                            .typeMime(piece.getTypeMime())
                            .taille((long) contenu.length)
                            .cleObjet(cleObjet)
                            .dateAjout(java.time.Instant.now())
                            .demande(d)
                            .build();
                    pieceJointeRepository.save(pj);
                }
                return null;
            });
        }

        viderPanierApresCommit(utilisateurId, laboratoireId, demande.getNumero());

        enregistrerAuditDemande("CREATION_DEMANDE", nomSchema, demande.getId(),
                null, StatutDemande.NOUVEAU.name(), null);
        notificationsLaboratoire.notifierApresCommit(com.backend.modules.utilisateur.entity.RoleUtilisateur.RESPONSABLE, laboratoireId,
                "DEMANDE_SOUMISE", "Nouvelle demande " + demande.getNumero(),
                "Un client a soumis une demande : elle attend votre décision.", "/app/demandes-clients");

        Map<String, Object> evenementDemande = new HashMap<>();
        evenementDemande.put("demandeId", demande.getId());
        evenementDemande.put("referenceDemande", demande.getNumero());
        evenementDemande.put("titre", demande.getTitre());
        notificationN8nService.notifierClientApresCommit("demande-soumise", nomSchema, utilisateurId,
                evenementDemande);

        return obtenirDetailClient(utilisateurId, laboratoireId, demande.getId());
    }

    /** Essais actifs et tarifés du catalogue ; refuse la demande si l'un d'eux est indisponible. */
    private Map<Long, Essai> essaisDisponibles(String nomSchema, List<Long> essaiIds) {
        return tenantExecutor.inTenant(nomSchema, () -> {
            Map<Long, Essai> map = essaiRepository.findByIdsAvecDomaine(essaiIds).stream()
                    .collect(Collectors.toMap(Essai::getId, e -> e, (a, b) -> a));
            List<String> codesIndisponibles = new ArrayList<>();
            Map<Long, Essai> valides = new HashMap<>();
            for (Long id : essaiIds) {
                Essai e = map.get(id);
                if (e == null || !Boolean.TRUE.equals(e.getActif()) || e.getTarif() == null) {
                    codesIndisponibles.add(e == null ? "essai#" + id : e.getCode());
                } else {
                    valides.put(id, e);
                }
            }
            if (!codesIndisponibles.isEmpty()) {
                throw new BusinessRuleException("ESSAI_INDISPONIBLE",
                        "Essais indisponibles : " + String.join(", ", codesIndisponibles));
            }
            return valides;
        });
    }

    /**
     * Crée la demande (statut NOUVEAU, numéro AAAAMM-NNN-XXXX) et une ligne par essai au tarif du
     * catalogue. En cas de conflit sur le numéro, jusqu'à {@code MAX_ESSAIS_NUMERO} essais.
     */
    private Demande enregistrerNouvelleDemande(String nomSchema, Long ficheClientId, List<Long> essaiIds,
                                              Map<Long, Essai> essaisValides, String titre, String objectif,
                                              Long patientId) {
        String prefixe = LocalDate.now().format(FORMAT_PREFIXE) + "-";
        String suffixeAleatoire = "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        for (int tentative = 0; tentative < MAX_ESSAIS_NUMERO; tentative++) {
            try {
                return tenantExecutor.inTenant(nomSchema, () -> {
                    // LIKE 'AAAAMM-%' : sans le joker, aucune demande ne correspondait et la séquence restait à 001.
                    long maxSeq = demandeRepository.findMaxSequenceForPrefix(prefixe + "%");
                    String numero = prefixe + String.format("%03d", maxSeq + 1) + suffixeAleatoire;
                    Client client = ficheClientId == null ? null : clientRepository.findById(ficheClientId)
                            .orElseThrow(() -> new ResourceNotFoundException("Client", "id", ficheClientId));
                    Demande d = Demande.builder()
                            .numero(numero)
                            .titre(titre)
                            .objectif(objectif)
                            .dateSoumission(Instant.now())
                            .statut(StatutDemande.NOUVEAU.name())
                            .client(client)
                            .patient(patientId == null ? null
                                    : entityManager.getReference(com.backend.modules.patient.entity.Patient.class, patientId))
                            .build();
                    d = demandeRepository.save(d);
                    int index = 1;
                    for (Long essaiId : essaiIds) {
                        Essai ref = essaiRepository.getReferenceById(essaiId);
                        LigneEssai ligne = LigneEssai.builder()
                                .code(d.getNumero() + "-L" + index)
                                .statut(null)
                                .montant(essaisValides.get(essaiId).getTarif())
                                .demande(d)
                                .essai(ref)
                                .build();
                        ligneEssaiRepository.save(ligne);
                        index++;
                    }
                    return d;
                });
            } catch (DataIntegrityViolationException ex) {
                log.warn("Conflit sur le numéro de demande (tentative {}/{}).", tentative + 1, MAX_ESSAIS_NUMERO);
            }
        }
        throw new BusinessRuleException("NUMERO_INDISPONIBLE", "Impossible de générer un numéro de demande, réessayez.");
    }

    /**
     * Demande enregistrée par l'accueil (cas d'utilisation « Créer une demande d'analyse pour un
     * client sur site »). Deux circuits :
     * <ul>
     *   <li><b>CLIENT</b> (compte client) : statut NOUVEAU, le responsable accepte ou refuse ;</li>
     *   <li><b>PATIENT</b> sur site (fiche patient, sans compte) : acceptée d'office, facture émise
     *   aussitôt pour un paiement au guichet ; ses échantillons sont attendus sous 48 h, faute de
     *   quoi la demande est annulée automatiquement si rien n'a été payé
     *   ({@link com.backend.modules.accueil.service.DelaiEchantillonsPatient}).</li>
     * </ul>
     */
    public com.backend.modules.accueil.dto.DemandeAccueilDtos.DemandeCreeeDto creerParAccueil(
            com.backend.modules.accueil.dto.DemandeAccueilDtos.CreerDemandeAccueilRequest request) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        Long laboratoireId = acteur.getLaboratoireId();
        Laboratoire labo = exigerLaboratoireActif(laboratoireId);
        String nomSchema = labo.getNomSchema();
        boolean patientSurSite = request.type() == com.backend.modules.accueil.dto.DemandeAccueilDtos.TypeDemandeAccueil.PATIENT;

        // Validation des pièces jointes : max 2
        if (request.piecesJointes() != null && request.piecesJointes().size() > 2) {
            throw new BusinessRuleException("PIECES_JOINTES_MAX", "Maximum 2 pièces jointes autorisées.");
        }

        Long ficheClientId = null;
        if (patientSurSite) {
            if (request.patientId() == null) {
                throw new BusinessRuleException("PATIENT_OBLIGATOIRE", "Choisissez le patient.");
            }
        } else {
            Long clientId = request.clientUtilisateurId();
            if (clientId == null) {
                throw new BusinessRuleException("CLIENT_OBLIGATOIRE", "Choisissez le client.");
            }
            boolean rattache = tenantExecutor.inCentral(() ->
                    clientLaboratoireRepository.findByUtilisateur_IdAndLaboratoire_Id(clientId, laboratoireId).isPresent());
            if (!rattache) {
                throw new BusinessRuleException("CLIENT_NON_RATTACHE",
                        "Ce client n'est pas enregistré dans votre laboratoire : enregistrez-le d'abord.");
            }
            ficheClientId = clientService.assurerFicheLocale(clientId, nomSchema).getId();
        }
        if (request.patientId() != null) {
            boolean patientExiste = tenantExecutor.inTenant(nomSchema, () ->
                    entityManager.find(com.backend.modules.patient.entity.Patient.class, request.patientId()) != null);
            if (!patientExiste) {
                throw new ResourceNotFoundException("Patient", "id", request.patientId());
            }
        }
        List<Long> essaiIds = request.essaiIds().stream().distinct().toList();
        Map<Long, Essai> essaisValides = essaisDisponibles(nomSchema, essaiIds);
        Demande demande = enregistrerNouvelleDemande(nomSchema, ficheClientId, essaiIds, essaisValides,
                request.titre().trim(), texteOuNull(request.objectif()), request.patientId());

        // Ajout des pièces jointes
        final Long demandeIdPourPieces = demande.getId();
        if (request.piecesJointes() != null && !request.piecesJointes().isEmpty()) {
            tenantExecutor.inTenant(nomSchema, () -> {
                Demande d = charger(demandeIdPourPieces);
                for (var piece : request.piecesJointes()) {
                    String uuid = java.util.UUID.randomUUID().toString();
                    String code = uuid.substring(0, Math.min(50, uuid.length()));
                    String cleObjet = "pieces-jointes/" + nomSchema + "/" + code;
                    byte[] contenu = java.util.Base64.getDecoder().decode(piece.contenu());
                    stockageFichierService.televerser(cleObjet,
                            new java.io.ByteArrayInputStream(contenu), contenu.length, piece.typeMime());
                    PieceJointe pj = PieceJointe.builder()
                            .code(code)
                            .nomFichier(piece.nomFichier())
                            .typeMime(piece.typeMime())
                            .taille((long) contenu.length)
                            .cleObjet(cleObjet)
                            .dateAjout(java.time.Instant.now())
                            .demande(d)
                            .build();
                    pieceJointeRepository.save(pj);
                }
                return null;
            });
        }

        enregistrerAuditDemande("CREATION_DEMANDE", nomSchema, demande.getId(), null, StatutDemande.NOUVEAU.name(),
                patientSurSite ? "Demande patient enregistrée à l'accueil" : "Demande enregistrée à l'accueil pour le client");

        if (patientSurSite) {
            Long demandeId = demande.getId();
            demande = tenantExecutor.inTenant(nomSchema, () -> {
                Demande d = charger(demandeId);
                appliquerDecision(d, StatutDemande.ACCEPTEE, null);
                return demandeRepository.save(d);
            });
            enregistrerAuditDemande("ACCEPTATION_DEMANDE", nomSchema, demandeId, StatutDemande.NOUVEAU.name(),
                    StatutDemande.ACCEPTEE.name(), "Patient sur site : acceptée d'office, échantillons attendus sous 48 h");
            tenantExecutor.inTenant(nomSchema, () -> {
                planifierFacturationAutomatique(demandeId, false);
                return null;
            });
            notificationsLaboratoire.notifierApresCommit(com.backend.modules.utilisateur.entity.RoleUtilisateur.RESPONSABLE,
                    laboratoireId, "DEMANDE_PATIENT", "Demande patient " + demande.getNumero() + " à planifier",
                    "Demande d'un patient sur site, acceptée à l'accueil : affectez ses analyses.", "/app/planification");
        } else {
            notificationsLaboratoire.notifierApresCommit(com.backend.modules.utilisateur.entity.RoleUtilisateur.RESPONSABLE,
                    laboratoireId, "DEMANDE_SOUMISE", "Nouvelle demande " + demande.getNumero(),
                    "Demande enregistrée à l'accueil : elle attend votre décision.", "/app/demandes-clients");
        }
        BigDecimal total = essaiIds.stream().map(id -> essaisValides.get(id).getTarif())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new com.backend.modules.accueil.dto.DemandeAccueilDtos.DemandeCreeeDto(
                demande.getId(), demande.getNumero(), essaiIds.size(), total, demande.getStatut());
    }

    private static String texteOuNull(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    /** Statuts où le client peut encore annuler : avant le démarrage de toute analyse. */
    private static final List<String> STATUTS_ANNULABLES = StatutDemande.noms(List.of(
            StatutDemande.NOUVEAU, StatutDemande.ACCEPTEE, StatutDemande.ECHANTILLONS_RECUS, StatutDemande.PLANIFIEE));

    /**
     * Annule une demande du client : seulement si elle est <b>impayée</b> (aucun paiement, même
     * partiel) et qu'aucune analyse n'a démarré. Une facture déjà émise est annulée par un avoir.
     * Le logiciel ne gère pas les remboursements : une demande payée ne s'annule jamais.
     */
    public DemandeDetailClientDto annuler(Long utilisateurId, Long laboratoireId,
                                          Long demandeId, String motif) {
        Laboratoire labo = exigerLaboratoireExistant(laboratoireId);
        String nomSchema = labo.getNomSchema();
        String motifPropre = motif.trim();

        String statutAvant = tenantExecutor.inTenant(nomSchema, () -> {
            Demande demande = demandeRepository.findByIdAndClient_UtilisateurId(demandeId, utilisateurId)
                    .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", demandeId));
            if (!STATUTS_ANNULABLES.contains(demande.getStatut())) {
                throw new BusinessRuleException("ANNULATION_IMPOSSIBLE",
                        "Cette demande ne peut plus être annulée : les analyses ont déjà commencé.");
            }
            if (annulationFactures.demandePayee(demandeId)) {
                throw new BusinessRuleException("DEMANDE_PAYEE",
                        "Cette demande a déjà été payée (en totalité ou en partie) : elle ne peut plus être annulée.");
            }
            String avant = demande.getStatut();
            if (demandeRepository.annulerSiStatut(demandeId, motifPropre, STATUTS_ANNULABLES) == 0) {
                throw new BusinessRuleException("ANNULATION_IMPOSSIBLE",
                        "Cette demande ne peut plus être annulée.");
            }
            annulationFactures.annulerParAvoir(demandeId, "Demande annulée par le client : " + motifPropre);
            return avant;
        });

        enregistrerAuditDemande("ANNULATION_DEMANDE", nomSchema, demandeId,
                StatutDemande.depuis(statutAvant).name(), StatutDemande.ANNULEE.name(), motifPropre);
        String numeroAnnule = tenantExecutor.inTenant(nomSchema, () ->
                demandeRepository.findById(demandeId).map(Demande::getNumero).orElse(""));
        notificationsLaboratoire.notifierApresCommit(com.backend.modules.utilisateur.entity.RoleUtilisateur.RESPONSABLE, laboratoireId,
                "DEMANDE_ANNULEE", "Demande " + numeroAnnule + " annulée par le client",
                "Motif : " + motifPropre, "/app/demandes-clients");

        return obtenirDetailClient(utilisateurId, laboratoireId, demandeId);
    }

    /**
     * Détail enrichi d'une demande du client. N'expose pas de limites de référence,
     * de seuils, d'identifiants d'utilisateurs ni de commentaires internes.
     */
    public DemandeDetailClientDto obtenirDetailClient(Long utilisateurId, Long laboratoireId, Long demandeId) {
        Laboratoire labo = exigerLaboratoireExistant(laboratoireId);
        String nomSchema = labo.getNomSchema();

        Demande demande = tenantExecutor.inTenant(nomSchema, () ->
                demandeRepository.findByIdAndClient_UtilisateurId(demandeId, utilisateurId)
                        .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", demandeId)));

        List<LigneEssaiClientDto> lignesDto = tenantExecutor.inTenant(nomSchema, () ->
                ligneEssaiRepository.findByDemande_IdIn(List.of(demandeId)).stream()
                        .map(this::toLigneClient)
                        .toList());

        List<EchantillonClientDto> echantillonsDto = tenantExecutor.inTenant(nomSchema, () ->
                echantillonRepository.findByDemande_Id(demandeId, PageRequest.of(0, 50))
                        .getContent().stream()
                        .map(this::toEchantillonClient)
                        .toList());

        String objetAudit = nomSchema + "/Demande#" + demandeId;
        List<HistoriqueEntreeDto> historiqueDto = tenantExecutor.inCentral(() ->
                journalAuditRepository.findByObjet(objetAudit,
                                PageRequest.of(0, 100, Sort.by(Sort.Direction.ASC, "dateAction")))
                        .getContent().stream()
                        .map(ja -> toHistorique(ja, utilisateurId))
                        .toList());

        List<DocumentDemandeDto> documentsDto = tenantExecutor.inTenant(nomSchema, () ->
                pieceJointeRepository.findByDemande_Id(demandeId).stream()
                        .map(this::toDocument)
                        .toList());

        BigDecimal total = lignesDto.stream()
                .map(LigneEssaiClientDto::getTarif)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return DemandeDetailClientDto.builder()
                .id(demande.getId())
                .reference(demande.getNumero())
                .titre(demande.getTitre())
                .objectif(demande.getObjectif())
                .statut(StatutDemande.depuis(demande.getStatut()))
                .dateSoumission(demande.getDateSoumission())
                .motif(demande.getMotif())
                .laboratoireNom(labo.getRaisonSociale())
                .laboratoireId(labo.getId())
                .lignes(lignesDto)
                .total(total)
                .echantillons(echantillonsDto)
                .historique(historiqueDto)
                .documents(documentsDto)
                .annulable(STATUTS_ANNULABLES.contains(demande.getStatut())
                        && !tenantExecutor.inTenant(nomSchema, () -> annulationFactures.demandePayee(demandeId)))
                .build();
    }

    // ------------------------------------------------------------------
    // Liste des demandes du client (tous laboratoires)
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public DemandeDto trouverParId(Long id) {
        Demande demande = charger(id);
        verifierProprieteClient(demande);
        return toDto(demande, TenantContext.getCurrentTenant(), null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<DemandeDto> listerParClient(Long clientId, Pageable pageable) {
        return demandeRepository.findByClient_Id(clientId, pageable)
                .map(d -> toDto(d, TenantContext.getCurrentTenant(), null, null, null));
    }

    @Transactional(readOnly = true)
    public Page<DemandeDto> listerMesDemandes(Pageable pageable) {
        UtilisateurPrincipal principal = SecurityUtils.principalCourant();
        return demandeRepository.findByClient_UtilisateurId(principal.getId(), pageable)
                .map(d -> toDto(d, TenantContext.getCurrentTenant(), null, null, null));
    }

    /**
     * Liste toutes les demandes du client, tous laboratoires confondus.
     * Un laboratoire défaillant (schema inaccessible, suspendu) ne casse pas la liste.
     */
    public List<DemandeDto> listerToutesMesDemandes() {
        UtilisateurPrincipal principal = SecurityUtils.principalCourant();
        List<ClientLaboratoire> liaisons = tenantExecutor.inCentral(
                () -> clientLaboratoireRepository.findByUtilisateur_Id(principal.getId()));
        List<DemandeDto> resultats = new ArrayList<>();
        for (ClientLaboratoire liaison : liaisons) {
            String nomSchema = liaison.getLaboratoire().getNomSchema();
            String code = liaison.getLaboratoire().getCode();
            String nom = liaison.getLaboratoire().getRaisonSociale();
            try {
                List<DemandeDto> duTenant = tenantExecutor.inTenant(nomSchema, () -> {
                    List<Demande> demandes = demandeRepository.findByClient_UtilisateurId(principal.getId());
                    if (demandes.isEmpty()) {
                        return List.<DemandeDto>of();
                    }
                    List<Long> demandeIds = demandes.stream().map(Demande::getId).toList();
                    Map<Long, BigDecimal> totaux = ligneEssaiRepository
                            .findByDemande_IdIn(demandeIds).stream()
                            .collect(Collectors.groupingBy(
                                    l -> l.getDemande().getId(),
                                    Collectors.reducing(BigDecimal.ZERO, LigneEssai::getMontant, BigDecimal::add)));
                    return demandes.stream()
                            .map(d -> toDto(d, code, nom, totaux.getOrDefault(d.getId(), BigDecimal.ZERO),
                                    liaison.getLaboratoire().getId()))
                            .toList();
                });
                resultats.addAll(duTenant);
            } catch (Exception e) {
                log.warn("Impossible de lire les demandes du laboratoire {} ({}).", code, e.getMessage());
            }
        }
        resultats.sort(Comparator.comparing(DemandeDto::getDateSoumission,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return resultats;
    }

    @Transactional(readOnly = true)
    public Page<DemandeDto> listerParStatut(StatutDemande statut, Pageable pageable) {
        return demandeRepository.findByStatut(statut.name(), pageable)
                .map(d -> toDto(d, TenantContext.getCurrentTenant(), null, null, null));
    }

    // ------------------------------------------------------------------
    // Endpoints laboratoire
    // ------------------------------------------------------------------

    @Transactional
    public DemandeDto changerStatut(Long id, StatutDemande statut) {
        if (statut == StatutDemande.ACCEPTEE || statut == StatutDemande.REFUSEE
                || statut == StatutDemande.EN_VALIDATION || statut == StatutDemande.TERMINEE) {
            exigerRoleDecision(statut);
        }
        if (statut == StatutDemande.ACCEPTEE) {
            Demande acceptee = enregistrerAcceptation(id);
            enregistrerAuditDemande("ACCEPTATION_DEMANDE",
                    TenantContext.getCurrentTenant(), id,
                    StatutDemande.NOUVEAU.name(), StatutDemande.ACCEPTEE.name(), null);
            planifierFacturationAutomatique(id, true);
            informerClientDecision(acceptee, "Acceptée");
            return toDto(acceptee, TenantContext.getCurrentTenant(), null, null, null);
        }
        if (statut == StatutDemande.REFUSEE) {
            throw new BusinessRuleException("MOTIF_OBLIGATOIRE",
                    "Le refus d'une demande exige un motif.");
        }
        // Les autres statuts suivent le workflow (CDC 2.2.1) et ne se forcent jamais à la main :
        // ECHANTILLONS_RECUS à la réception complète, PLANIFIEE quand tout est affecté, EN_COURS au premier
        // « Démarrer », EN_VALIDATION quand toutes les analyses sont closes, TERMINEE à l'envoi du rapport
        // signé, ANNULEE par le client (avec motif), NOUVEAU à la création.
        throw new BusinessRuleException("STATUT_AUTOMATIQUE",
                "Le statut « " + statut.name() + " » est fixé automatiquement par le workflow : "
                        + "il ne peut pas être modifié directement.");
    }

    @Transactional(readOnly = true)
    public PageResponse<DemandeResumeDto> listerPourLaboratoire(
            String q, String statut, String tri, String direction, int page, int size) {
        String recherche = normaliserRecherche(q);
        StatutDemande statutFiltre = normaliserStatutFiltre(statut);
        boolean filtrerStatut = statutFiltre != null;
        List<String> statuts = filtrerStatut ? statutFiltre.aliasesPersistés() : List.of("_");
        int pageSafe = Math.max(page, 0);
        int sizeSafe = size < 1 ? 20 : Math.min(size, PAGE_SIZE_MAX);
        String proprieteTri = switch (tri) {
            case "reference" -> "numero";
            case "dateSoumission" -> "dateSoumission";
            default -> "dateSoumission";
        };
        Sort.Direction sensTri = "asc".equalsIgnoreCase(direction)
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(pageSafe, sizeSafe, Sort.by(sensTri, proprieteTri));
        Page<DemandeResumeDto> resultat = demandeRepository.rechercher(recherche, filtrerStatut, statuts, pageable)
                .map(this::toResume);
        return PageResponse.from(resultat);
    }

    @Transactional(readOnly = true)
    public IndicateursDemandesDto indicateursLaboratoire() {
        long total = demandeRepository.count();
        return IndicateursDemandesDto.builder()
                .enAttente(compter(StatutDemande.NOUVEAU))
                .acceptees(compter(StatutDemande.ACCEPTEE))
                .refusees(compter(StatutDemande.REFUSEE))
                .total(total)
                .build();
    }

    @Transactional(readOnly = true)
    public DemandeLaboratoireDto detailLaboratoire(Long id) {
        return construireDetail(charger(id));
    }

    @Transactional
    public DemandeLaboratoireDto accepter(Long id) {
        exigerRoleDecision(StatutDemande.ACCEPTEE);
        Demande demande = enregistrerAcceptation(id);
        enregistrerAuditDemande("ACCEPTATION_DEMANDE",
                TenantContext.getCurrentTenant(), id,
                StatutDemande.NOUVEAU.name(), StatutDemande.ACCEPTEE.name(), null);
        planifierFacturationAutomatique(id, true);
        Demande acceptee = demandeRepository.save(demande);
        informerClientDecision(acceptee, "Acceptée");
        notificationsLaboratoire.notifierApresCommit(com.backend.modules.utilisateur.entity.RoleUtilisateur.ACCUEIL,
                SecurityUtils.principalCourant().getLaboratoireId(),
                "DEMANDE_ACCEPTEE", "Échantillons attendus : demande " + acceptee.getNumero(),
                "La demande a été acceptée : préparez la réception de ses échantillons.", "/app/reception");
        return construireDetail(acceptee);
    }

    @Transactional
    public DemandeLaboratoireDto refuser(Long id, String motif) {
        exigerRoleDecision(StatutDemande.REFUSEE);
        Demande demande = chargerPourDecision(id);
        exigerNouvelle(demande);
        appliquerDecision(demande, StatutDemande.REFUSEE, validerMotif(motif));
        Demande sauvegardee = demandeRepository.save(demande);
        enregistrerAuditDemande("REFUS_DEMANDE",
                TenantContext.getCurrentTenant(), id,
                StatutDemande.NOUVEAU.name(), StatutDemande.REFUSEE.name(), sauvegardee.getMotif());
        informerClientDecision(sauvegardee, "Refusée");
        publierDemandeRefusee(sauvegardee);
        return construireDetail(sauvegardee);
    }

    /** Prévient le client par e-mail de la décision, après validation de la transaction. */
    private void informerClientDecision(Demande demande, String libelleStatut) {
        Long utilisateurId = demande.getClient() == null ? null : demande.getClient().getUtilisateurId();
        if (utilisateurId == null) {
            return;
        }
        String reference = demande.getNumero();
        notificationsLaboratoire.notifierUtilisateurApresCommit(utilisateurId, "DEMANDE_STATUT_MODIFIE",
                "Mise à jour de votre demande " + reference,
                "Votre demande est maintenant « " + libelleStatut + " ».", "/app/demandes");
        if (n8nPublisher.estConfigure()) {
            // L'e-mail détaillé part par n8n : W2 demande-acceptee ou W3 demande-refusee.
            return;
        }
        com.backend.common.util.ApresCommit.executer(() -> {
            try {
                Utilisateur client = tenantExecutor.inCentral(() ->
                        utilisateurRepository.findById(utilisateurId).orElse(null));
                if (client != null && client.getEmail() != null) {
                    String nom = ((client.getPrenom() == null ? "" : client.getPrenom() + " ")
                            + (client.getNom() == null ? "" : client.getNom())).trim();
                    emailService.envoyerNotificationDemande(client.getEmail(), nom, reference, libelleStatut);
                }
            } catch (Exception ex) {
                log.warn("E-mail de décision non envoyé pour la demande {} : {}", reference, ex.getMessage());
            }
        });
    }

    private Demande enregistrerAcceptation(Long id) {
        Demande demande = chargerPourDecision(id);
        exigerNouvelle(demande);
        appliquerDecision(demande, StatutDemande.ACCEPTEE, null);
        return demandeRepository.save(demande);
    }

    /**
     * Émet la facture après le commit de l'acceptation ; si {@code informerClient}, publie ensuite
     * l'événement n8n {@code demande-acceptee} (W2), qui a besoin du numéro de facture.
     */
    private void planifierFacturationAutomatique(Long demandeId, boolean informerClient) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        String nomSchema = TenantContext.getCurrentTenant();
        Runnable emission = () -> {
            com.backend.modules.facturation.dto.FactureAdminDto facture = null;
            try {
                facture = facturationAdminService.emettrePourDemande(
                        demandeId, null, acteur, nomSchema, true);
            } catch (BusinessRuleException ex) {
                if (!"FACTURE_DEJA_EMISE".equals(ex.getCode())
                        && !"DEMANDE_SANS_MONTANT".equals(ex.getCode())) {
                    log.warn("Émission automatique ignorée demandeId={} code={}", demandeId, ex.getCode());
                }
            } catch (Exception ex) {
                log.warn("Émission automatique ignorée demandeId={} code=ERREUR_TECHNIQUE", demandeId);
            }
            if (informerClient) {
                publierDemandeAcceptee(demandeId, nomSchema, facture);
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    emission.run();
                }
            });
        } else {
            emission.run();
        }
    }

    /** W2 : e-mail au client (n8n) avec la facture et les échantillons à déposer. */
    private void publierDemandeAcceptee(Long demandeId, String nomSchema,
                                        com.backend.modules.facturation.dto.FactureAdminDto facture) {
        try {
            Map<String, Object> champs = new HashMap<>();
            Long utilisateurId = tenantExecutor.inTenant(nomSchema, () -> {
                Demande demande = charger(demandeId);
                champs.put("demandeId", demande.getId());
                champs.put("referenceDemande", demande.getNumero());
                champs.put("titre", demande.getTitre());
                List<LigneEssai> lignes = ligneEssaiRepository.findByDemande_Id(demandeId);
                champs.put("analyses", lignes.stream()
                        .map(l -> l.getEssai() == null ? l.getCode() : l.getEssai().getDesignation())
                        .distinct().toList());
                List<Long> essaiIds = lignes.stream().filter(l -> l.getEssai() != null)
                        .map(l -> l.getEssai().getId()).distinct().toList();
                champs.put("echantillons", essaiIds.isEmpty() ? List.of()
                        : exigenceEchantillonRepository.findByEssai_IdIn(essaiIds).stream()
                        .map(DemandeService::decrireEchantillon).distinct().toList());
                return demande.getClient() == null ? null : demande.getClient().getUtilisateurId();
            });
            if (utilisateurId == null) {
                return;
            }
            if (facture != null) {
                champs.put("numeroFacture", facture.getNumero());
                champs.put("montant", facture.getMontantHt() == null ? null
                        : facture.getMontantHt().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ','));
                champs.put("dateEcheance", facture.getDateEcheance() == null ? null
                        : facture.getDateEcheance().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            }
            tenantExecutor.inCentral(() -> laboratoireRepository.findByNomSchema(nomSchema)).ifPresent(labo -> {
                String adresse = java.util.stream.Stream.of(labo.getAdresse(), labo.getCodePostal(), labo.getVille())
                        .filter(v -> v != null && !v.isBlank()).collect(java.util.stream.Collectors.joining(", "));
                champs.put("adresseLaboratoire", adresse.isBlank() ? null : adresse);
                champs.put("telephoneLaboratoire", labo.getTelephone());
            });
            champs.put("lienDemande", lienFrontend("/app/demandes"));
            notificationN8nService.notifierClientMaintenant("demande-acceptee", nomSchema, utilisateurId, champs);
        } catch (RuntimeException ex) {
            log.warn("Publication n8n demande-acceptee ignorée demandeId={} : {}", demandeId,
                    ex.getClass().getSimpleName());
        }
    }

    /** W3 : e-mail au client (n8n) avec le motif du refus. */
    private void publierDemandeRefusee(Demande demande) {
        Long utilisateurId = demande.getClient() == null ? null : demande.getClient().getUtilisateurId();
        if (utilisateurId == null) {
            return;
        }
        Map<String, Object> champs = new HashMap<>();
        champs.put("demandeId", demande.getId());
        champs.put("referenceDemande", demande.getNumero());
        champs.put("titre", demande.getTitre());
        champs.put("motif", demande.getMotif());
        champs.put("lienDemande", lienFrontend("/app/demandes"));
        champs.put("lienCatalogue", lienFrontend("/laboratoires"));
        notificationN8nService.notifierClientApresCommit("demande-refusee", TenantContext.getCurrentTenant(),
                utilisateurId, champs);
    }

    private static String decrireEchantillon(com.backend.modules.essai.entity.ExigenceEchantillon e) {
        StringBuilder texte = new StringBuilder(e.getNature() == null ? "Échantillon" : e.getNature());
        if (e.getQuantiteMinimale() != null) {
            texte.append(" : ").append(e.getQuantiteMinimale().stripTrailingZeros().toPlainString().replace('.', ','));
            if (e.getUnite() != null) {
                texte.append(' ').append(e.getUnite());
            }
            texte.append(" minimum");
        }
        if (e.getEtatConservation() != null && !e.getEtatConservation().isBlank()) {
            texte.append(" (").append(e.getEtatConservation().trim()).append(')');
        }
        return texte.toString();
    }

    private String lienFrontend(String chemin) {
        return frontendUrl.replaceAll("/$", "") + chemin;
    }

    private void exigerNouvelle(Demande demande) {
        if (!StatutDemande.estNouvelle(demande.getStatut())) {
            throw new BusinessRuleException("DEMANDE_DEJA_TRAITEE",
                    "Cette demande ne peut plus être acceptée ou refusée.");
        }
    }

    private void appliquerDecision(Demande demande, StatutDemande statut, String motif) {
        UtilisateurPrincipal principal = SecurityUtils.principalCourant();
        demande.setStatut(statut.name());
        demande.setDateDecision(Instant.now());
        demande.setDecideurId(principal.getId());
        demande.setMotif(motif);
    }

    private String validerMotif(String motif) {
        if (motif == null || motif.isBlank()) {
            throw new BusinessRuleException("MOTIF_OBLIGATOIRE",
                    "Le motif du refus est obligatoire.");
        }
        String propre = motif.trim();
        if (propre.length() < MOTIF_MIN) {
            throw new BusinessRuleException("MOTIF_TROP_COURT",
                    "Le motif doit contenir au moins 5 caractères.");
        }
        if (propre.length() > MOTIF_MAX) {
            throw new BusinessRuleException("MOTIF_TROP_LONG",
                    "Le motif ne peut pas dépasser 2000 caractères.");
        }
        return propre;
    }

    private String normaliserRecherche(String q) {
        if (q == null || q.isBlank()) {
            return "";
        }
        String trimmed = q.trim();
        if (trimmed.length() > 100) {
            throw new BusinessRuleException("RECHERCHE_TROP_LONGUE",
                    "La recherche ne peut pas dépasser 100 caractères.");
        }
        return trimmed;
    }

    private StatutDemande normaliserStatutFiltre(String statut) {
        if (statut == null || statut.isBlank()) {
            return null;
        }
        StatutDemande lu = StatutDemande.depuis(statut.trim());
        if (lu == null) {
            throw new BusinessRuleException("STATUT_INVALIDE", "Statut de demande inconnu.");
        }
        return lu;
    }

    private long compter(StatutDemande statut) {
        long total = 0;
        for (String alias : statut.aliasesPersistés()) {
            total += demandeRepository.countByStatut(alias);
        }
        return total;
    }

    private DemandeResumeDto toResume(Demande demande) {
        return DemandeResumeDto.builder()
                .id(demande.getId())
                .reference(demande.getNumero())
                .objet(demande.getTitre())
                .statut(StatutDemande.depuis(demande.getStatut()))
                .demandeur(libelleDemandeur(demande))
                .dateSoumission(demande.getDateSoumission())
                .dateDecision(demande.getDateDecision())
                .decisionPossible(StatutDemande.estNouvelle(demande.getStatut()))
                .build();
    }

    private String libelleDemandeur(Demande demande) {
        if (demande.getClient() != null && demande.getClient().getRaisonSociale() != null
                && !demande.getClient().getRaisonSociale().isBlank()) {
            return demande.getClient().getRaisonSociale();
        }
        if (demande.getPatient() != null) {
            return nomComplet(demande.getPatient().getPrenom(), demande.getPatient().getNom());
        }
        return null;
    }

    private DemandeLaboratoireDto construireDetail(Demande demande) {
        Long id = demande.getId();
        List<LigneEssai> lignes = ligneEssaiRepository.findByDemande_Id(id);
        List<PieceJointe> pieces = pieceJointeRepository.findByDemande_Id(id);
        List<Echantillon> echantillons = echantillonRepository
                .findByDemande_Id(id, PageRequest.of(0, 50))
                .getContent();

        Client client = demande.getClient();
        Patient patient = demande.getPatient();
        for (LigneEssai ligne : lignes) {
            Essai essai = ligne.getEssai();
            if (essai != null) {
                essai.getDesignation();
            }
        }

        Set<Long> utilisateurIds = new HashSet<>();
        if (demande.getDecideurId() != null) {
            utilisateurIds.add(demande.getDecideurId());
        }
        if (client != null && client.getUtilisateurId() != null) {
            utilisateurIds.add(client.getUtilisateurId());
        }
        Map<Long, Utilisateur> utilisateurs = chargerUtilisateurs(utilisateurIds);
        Utilisateur contactClient = client == null || client.getUtilisateurId() == null
                ? null
                : utilisateurs.get(client.getUtilisateurId());
        Utilisateur decideur = demande.getDecideurId() == null
                ? null
                : utilisateurs.get(demande.getDecideurId());

        return DemandeLaboratoireDto.builder()
                .id(demande.getId())
                .reference(demande.getNumero())
                .objet(demande.getTitre())
                .objectif(demande.getObjectif())
                .statut(StatutDemande.depuis(demande.getStatut()))
                .dateSoumission(demande.getDateSoumission())
                .dateDecision(demande.getDateDecision())
                .motif(demande.getMotif())
                .decideurId(demande.getDecideurId())
                .decideurNom(decideur == null ? null : nomComplet(decideur.getPrenom(), decideur.getNom()))
                .decisionPossible(StatutDemande.estNouvelle(demande.getStatut()))
                .client(client == null ? null : toClientDto(client, contactClient))
                .patient(patient == null ? null : toPatientDto(patient))
                .analyses(lignes.stream().map(this::toAnalyse).toList())
                .echantillons(echantillons.stream().map(this::toEchantillon).toList())
                .documents(pieces.stream().map(this::toDocument).toList())
                .build();
    }

    private Map<Long, Utilisateur> chargerUtilisateurs(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return tenantExecutor.inCentral(() -> {
            Map<Long, Utilisateur> map = new HashMap<>();
            utilisateurRepository.findAllById(ids).forEach(u -> map.put(u.getId(), u));
            return map;
        });
    }

    private ClientDemandeDto toClientDto(Client client, Utilisateur contact) {
        return ClientDemandeDto.builder()
                .id(client.getId())
                .code(client.getCode())
                .raisonSociale(client.getRaisonSociale())
                .ice(client.getIce())
                .adresse(client.getAdresse())
                .nomComplet(contact == null ? null : nomComplet(contact.getPrenom(), contact.getNom()))
                .email(contact == null ? null : contact.getEmail())
                .telephone(contact == null ? null : contact.getTelephone())
                .build();
    }

    private PatientDemandeDto toPatientDto(Patient patient) {
        return PatientDemandeDto.builder()
                .id(patient.getId())
                .code(patient.getCode())
                .nomComplet(nomComplet(patient.getPrenom(), patient.getNom()))
                .dateNaissance(patient.getDateNaissance())
                .telephone(patient.getTelephone())
                .email(patient.getEmail())
                .build();
    }

    private AnalyseDemandeeDto toAnalyse(LigneEssai ligne) {
        Essai essai = ligne.getEssai();
        return AnalyseDemandeeDto.builder()
                .id(ligne.getId())
                .code(essai == null ? ligne.getCode() : essai.getCode())
                .designation(essai == null ? null : essai.getDesignation())
                .methode(essai == null ? null : essai.getMethode())
                .unite(essai == null ? null : essai.getUnite())
                .tarif(essai == null ? null : essai.getTarif())
                .montant(ligne.getMontant())
                .statut(ligne.getStatut() == null ? null : ligne.getStatut().name())
                .etatEchantillon(ligne.getEchantillon() == null ? "ATTENDU"
                        : Boolean.TRUE.equals(ligne.getEchantillon().getConformite()) ? "CONFORME" : "NON_CONFORME")
                .affectee(ligne.getTechnicienId() != null)
                .build();
    }

    private EchantillonDemandeDto toEchantillon(Echantillon echantillon) {
        return EchantillonDemandeDto.builder()
                .id(echantillon.getId())
                .reference(echantillon.getReference())
                .nature(echantillon.getNature())
                .dateReception(echantillon.getDateReception())
                .conformite(echantillon.getConformite())
                .build();
    }

    private DocumentDemandeDto toDocument(PieceJointe piece) {
        return DocumentDemandeDto.builder()
                .id(piece.getId())
                .code(piece.getCode())
                .nomFichier(piece.getNomFichier())
                .typeMime(piece.getTypeMime())
                .taille(piece.getTaille())
                .dateAjout(piece.getDateAjout())
                .build();
    }

    /** Enregistrement pour télécharger une pièce jointe d'une demande. */
    public record FichierPieceJointe(String nomFichier, String typeMime, byte[] contenu) {
    }

    /**
     * Télécharge une pièce jointe d'une demande.
     * Vérifie que la pièce jointe appartient à la demande.
     */
    @Transactional(readOnly = true)
    public FichierPieceJointe telechargerPieceJointe(Long demandeId, Long pieceJointeId) {
        Demande demande = charger(demandeId);
        PieceJointe piece = pieceJointeRepository.findById(pieceJointeId)
                .orElseThrow(() -> new ResourceNotFoundException("Pièce jointe", "id", pieceJointeId));
        if (!piece.getDemande().getId().equals(demande.getId())) {
            throw new BusinessRuleException("PIECE_JOINTE_DEMANDE_INVALIDE",
                    "Cette pièce jointe n'appartient pas à cette demande.");
        }
        try (java.io.InputStream stream = stockageFichierService.telecharger(piece.getCleObjet())) {
            byte[] contenu = stream.readAllBytes();
            return new FichierPieceJointe(piece.getNomFichier(), piece.getTypeMime(), contenu);
        } catch (java.io.IOException ex) {
            throw new BusinessRuleException("LECTURE_FICHIER_ECHOUEE",
                    "Impossible de lire le fichier : " + ex.getMessage());
        }
    }

    /**
     * Télécharge une pièce jointe d'une demande du client.
     * Vérifie que la demande appartient au client.
     */
    @Transactional(readOnly = true)
    public FichierPieceJointe telechargerPieceJointeClient(Long utilisateurId, Long laboratoireId, Long demandeId, Long pieceJointeId) {
        Laboratoire labo = exigerLaboratoireExistant(laboratoireId);
        String nomSchema = labo.getNomSchema();

        Demande demande = tenantExecutor.inTenant(nomSchema, () ->
                demandeRepository.findByIdAndClient_UtilisateurId(demandeId, utilisateurId)
                        .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", demandeId)));

        PieceJointe piece = tenantExecutor.inTenant(nomSchema, () ->
                pieceJointeRepository.findById(pieceJointeId)
                        .orElseThrow(() -> new ResourceNotFoundException("Pièce jointe", "id", pieceJointeId)));

        if (!piece.getDemande().getId().equals(demande.getId())) {
            throw new BusinessRuleException("PIECE_JOINTE_DEMANDE_INVALIDE",
                    "Cette pièce jointe n'appartient pas à cette demande.");
        }

        try (java.io.InputStream stream = stockageFichierService.telecharger(piece.getCleObjet())) {
            byte[] contenu = stream.readAllBytes();
            return new FichierPieceJointe(piece.getNomFichier(), piece.getTypeMime(), contenu);
        } catch (java.io.IOException ex) {
            throw new BusinessRuleException("LECTURE_FICHIER_ECHOUEE",
                    "Impossible de lire le fichier : " + ex.getMessage());
        }
    }

    private static String nomComplet(String prenom, String nom) {
        String gauche = prenom == null ? "" : prenom.trim();
        String droite = nom == null ? "" : nom.trim();
        String complet = (gauche + " " + droite).trim();
        return complet.isEmpty() ? null : complet;
    }

    /**
     * Charge la demande verrouillée : deux décisions simultanées (accepter et refuser, ou deux
     * acceptations) s'exécutent l'une après l'autre, et la seconde voit le statut déjà changé.
     */
    private Demande chargerPourDecision(Long id) {
        return demandeRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", id));
    }

    private Demande charger(Long id) {
        return demandeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", id));
    }

    private static void exigerRoleDecision(StatutDemande statut) {
        RoleUtilisateur role = SecurityUtils.principalCourant().getRole();
        if (statut == StatutDemande.ACCEPTEE || statut == StatutDemande.REFUSEE) {
            if (role != RoleUtilisateur.RESPONSABLE) {
                throw new AccessDeniedException("Seul le responsable peut accepter ou refuser une demande.");
            }
            return;
        }
        if (role != RoleUtilisateur.RESPONSABLE && role != RoleUtilisateur.ADMINISTRATEUR) {
            throw new BusinessRuleException("DECISION_RESERVEE_AU_ROLE",
                    "Le passage à acceptée, refusée, en validation ou terminée est réservé au responsable ou à l'administrateur.");
        }
    }

    private void verifierProprieteClient(Demande demande) {
        UtilisateurPrincipal principal = SecurityUtils.principalCourant();
        if (!principal.isClient()) {
            return;
        }
        Long proprietaire = demande.getClient() == null ? null : demande.getClient().getUtilisateurId();
        if (proprietaire == null || !proprietaire.equals(principal.getId())) {
            throw new UnauthorizedTenantException("Cette demande ne vous appartient pas");
        }
    }

    private DemandeDto toDto(Demande d, String laboratoireCode, String laboratoireNom,
                             BigDecimal total, Long laboratoireId) {
        Long clientId = d.getClient() == null ? null : d.getClient().getId();
        return DemandeDto.builder()
                .id(d.getId())
                .reference(d.getNumero())
                .objet(d.getTitre())
                .statut(StatutDemande.depuis(d.getStatut()))
                .clientId(clientId)
                .laboratoireId(laboratoireId)
                .laboratoireCode(laboratoireCode)
                .laboratoireNom(laboratoireNom)
                .dateSoumission(d.getDateSoumission())
                .commentaire(d.getObjectif())
                .total(total)
                .build();
    }

    // ------------------------------------------------------------------
    // Helpers client (laboratoire, panier, audit, mapping)
    // ------------------------------------------------------------------

    private Laboratoire exigerLaboratoireExistant(Long laboratoireId) {
        return tenantExecutor.inCentral(() ->
                laboratoireRepository.findById(laboratoireId)
                        .orElseThrow(() -> new ResourceNotFoundException("Laboratoire", "id", laboratoireId)));
    }

    private Laboratoire exigerLaboratoireActif(Long laboratoireId) {
        return tenantExecutor.inCentral(() -> {
            Laboratoire l = laboratoireRepository
                    .findByIdAndStatut(laboratoireId, STATUT_LABORATOIRE_ACTIF)
                    .orElse(null);
            if (l != null && laboratoireRepository.aPersonnelActif(laboratoireId)) {
                return l;
            }
            if (l != null) {
                throw new BusinessRuleException("LABORATOIRE_INDISPONIBLE",
                        "Le laboratoire n'accepte pas encore de demandes : son équipe n'est pas active.");
            }
            if (laboratoireRepository.existsById(laboratoireId)) {
                throw new BusinessRuleException(
                        "LABORATOIRE_INDISPONIBLE", "Le laboratoire n'est pas actif.");
            }
            throw new ResourceNotFoundException("Laboratoire", "id", laboratoireId);
        });
    }

    private void viderPanierApresCommit(Long utilisateurId, Long laboratoireId, String numeroDemande) {
        try {
            tenantExecutor.inCentral(() -> {
                Optional<Panier> panierOpt = panierRepository
                        .findByUtilisateurIdAndLaboratoireId(utilisateurId, laboratoireId);
                panierOpt.ifPresent(p -> panierRepository.deleteById(p.getId()));
                return null;
            });
        } catch (Exception e) {
            log.warn("Impossible de vider le panier après création de la demande {} : {}",
                    numeroDemande, e.getMessage());
        }
    }

    private LigneEssaiClientDto toLigneClient(LigneEssai ligne) {
        Essai essai = ligne.getEssai();
        return LigneEssaiClientDto.builder()
                .essaiId(essai == null ? null : essai.getId())
                .code(ligne.getCode())
                .designation(essai == null ? null : essai.getDesignation())
                .domaineLibelle(essai == null || essai.getDomaine() == null ? null : essai.getDomaine().getLibelle())
                .tarif(ligne.getMontant())
                .statut(ligne.getStatut() == null ? null : ligne.getStatut().name())
                .build();
    }

    private EchantillonClientDto toEchantillonClient(Echantillon e) {
        return EchantillonClientDto.builder()
                .reference(e.getReference())
                .nature(e.getNature())
                .conformite(e.getConformite())
                .motif(e.getMotif())
                .build();
    }

    private HistoriqueEntreeDto toHistorique(JournalAudit ja, Long utilisateurId) {
        String acteur;
        if (ja.getUtilisateur() != null && ja.getUtilisateur().getId().equals(utilisateurId)) {
            acteur = "Vous";
        } else {
            acteur = "Laboratoire";
        }
        return HistoriqueEntreeDto.builder()
                .action(ja.getAction())
                .statutAvant(extraireStatut(ja.getValeurAvant()))
                .statutApres(extraireStatut(ja.getValeurApres()))
                .motif(ja.getMotif())
                .dateAction(ja.getDateAction())
                .acteur(acteur)
                .build();
    }

    private String extraireStatut(String json) {
        return com.backend.common.audit.StatutAudit.extraire(json);
    }

    /**
     * Enregistre une entrée d'audit pour une transition de statut de demande.
     * L'objet est qualifié par le schéma du laboratoire : {@code <nomSchema>/Demande#<id>}.
     * L'acteur est résolu dans le thread appelant ; l'écriture a lieu après le commit
     * (ou tout de suite hors transaction), via JournalAuditService.
     */
    private void enregistrerAuditDemande(String action, String nomSchema, Long demandeId,
                                         String statutAvant, String statutApres, String motif) {
        JournalAudit entree = construireEntreeAudit(action, nomSchema, demandeId,
                statutAvant, statutApres, motif);
        if (entree == null) {
            return;
        }
        // JournalAuditService diffère lui-même l'écriture après le commit (ApresCommit) : un second
        // report enregistré pendant un afterCommit ne serait jamais exécuté et l'audit serait perdu.
        journalAuditService.enregistrer(entree);
    }

    private JournalAudit construireEntreeAudit(String action, String nomSchema, Long demandeId,
                                               String statutAvant, String statutApres, String motif) {
        UtilisateurPrincipal principal = SecurityUtils.principalCourant();
        Utilisateur auteur = tenantExecutor.inCentral(() ->
                // Laboratoire chargé tout de suite : l'audit est écrit après le commit, hors session.
                utilisateurRepository.findByEmailWithRoleAndLaboratoire(principal.getEmail()).orElse(null));
        if (auteur == null) {
            log.warn("Audit {} ignoré : utilisateur introuvable pour {}", action, principal.getEmail());
            return null;
        }
        String objet = nomSchema + "/Demande#" + demandeId;
        String avant = statutAvant == null ? null : "{\"statut\":\"" + statutAvant + "\"}";
        String apres = statutApres == null ? null : "{\"statut\":\"" + statutApres + "\"}";
        return JournalAudit.builder()
                .code("AUD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .dateAction(Instant.now())
                .action(action)
                .objet(objet)
                .valeurAvant(avant)
                .valeurApres(apres)
                .motif(motif)
                .utilisateur(auteur)
                .build();
    }
}
