package com.backend.modules.plateforme.service;

import com.backend.common.audit.JournalAuditService;
import com.backend.common.exception.BusinessRuleException;
import com.backend.common.exception.ResourceNotFoundException;
import com.backend.common.exception.UnauthorizedTenantException;
import com.backend.common.tenant.TenantExecutor;
import com.backend.common.tenant.TenantProvisioner;
import com.backend.modules.plateforme.entity.HistoriqueStatutLaboratoire;
import com.backend.modules.plateforme.repository.HistoriqueStatutLaboratoireRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.backend.modules.demande.entity.StatutDemande;
import com.backend.modules.essai.entity.Essai;
import com.backend.modules.essai.entity.ExigenceEchantillon;
import com.backend.modules.essai.repository.EssaiRepository;
import com.backend.modules.essai.repository.ExigenceEchantillonRepository;
import com.backend.modules.plateforme.dto.*;
import com.backend.modules.plateforme.entity.*;
import com.backend.modules.plateforme.repository.DemandeIntegrationRepository;
import com.backend.modules.plateforme.repository.LaboratoireRepository;
import com.backend.modules.utilisateur.entity.Role;
import com.backend.modules.utilisateur.entity.RoleUtilisateur;
import com.backend.modules.utilisateur.entity.Utilisateur;
import com.backend.modules.utilisateur.repository.RoleRepository;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlateformeService {

    private static final String STATUT_ACTIF = StatutLabo.ACTIF.name();
    private static final String STATUT_DESACTIVE = StatutLabo.DESACTIVE.name();
    private static final Set<String> TRIS_AUTORISES = Set.of(
            "raisonSociale", "code", "ville", "email", "telephone", "dateCreation", "statut");

    private final LaboratoireRepository laboratoireRepository;
    private final DemandeIntegrationRepository demandeIntegrationRepository;
    private final RoleRepository roleRepository;
    private final TenantProvisioner tenantProvisioner;
    private final TenantExecutor tenantExecutor;
    private final EssaiRepository essaiRepository;
    private final ExigenceEchantillonRepository exigenceEchantillonRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final HistoriqueStatutLaboratoireRepository historiqueStatutRepository;
    private final JournalAuditService journalAuditService;
    private final ObjectMapper objectMapper;

    @Transactional
    public LaboratoireDto creerLaboratoire(CreerLaboratoireRequest request, String acteurEmail) {
        if (laboratoireRepository.existsByCode(request.getCode())) {
            throw new BusinessRuleException("CODE_LABORATOIRE_EXISTANT",
                    "Le code laboratoire '" + request.getCode() + "' est déjà utilisé");
        }

        String nomSchema = "lims_" + request.getCode();

        Laboratoire labo = Laboratoire.builder()
                .code(request.getCode())
                .raisonSociale(request.getNom())
                .nomSchema(nomSchema)
                .adresse(request.getAdresse())
                .telephone(request.getTelephone())
                .email(request.getEmailContact())
                .statut(STATUT_ACTIF)
                .build();

        // Le schéma d'abord : les migrations tenant lisent la table laboratoire et attendraient
        // une ligne insérée mais pas encore validée.
        tenantProvisioner.provisionner(labo, acteurEmail);
        labo = laboratoireRepository.save(labo);
        journalAuditService.enregistrer(
                "CREER_LABORATOIRE",
                "Laboratoire",
                labo.getId(),
                acteurEmail,
                null,
                snapshotLaboratoire(labo),
                null,
                labo.getId());
        log.info("Laboratoire créé : code={}, schema={}", labo.getCode(), labo.getNomSchema());

        return toDto(labo);
    }

    @Transactional(readOnly = true)
    public List<LaboratoirePublicDto> listerLaboratoiresPublics() {
        return laboratoireRepository.listerPubliables(STATUT_ACTIF).stream()
                .map(l -> enrichirCatalogue(toPublicDto(l), l.getNomSchema()))
                .toList();
    }

    /**
     * Domaines, nombre d'analyses et fourchette de tarifs du catalogue actif, pour l'annuaire,
     * la carte et les chiffres de la page d'accueil. Un catalogue illisible laisse ces champs vides.
     */
    private LaboratoirePublicDto enrichirCatalogue(LaboratoirePublicDto dto, String schema) {
        if (schema == null || schema.isBlank()) {
            return dto;
        }
        try {
            List<Essai> essais = tenantExecutor.inTenant(schema, essaiRepository::findActifsAvecDomaine);
            dto.setNombreAnalyses(essais.size());
            dto.setDomaines(essais.stream()
                    .map(e -> e.getDomaine() != null ? e.getDomaine().getLibelle() : null)
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .sorted()
                    .toList());
            essais.stream().map(Essai::getTarif).filter(java.util.Objects::nonNull)
                    .min(java.math.BigDecimal::compareTo).ifPresent(dto::setTarifMin);
            essais.stream().map(Essai::getTarif).filter(java.util.Objects::nonNull)
                    .max(java.math.BigDecimal::compareTo).ifPresent(dto::setTarifMax);
        } catch (RuntimeException ex) {
            log.warn("Catalogue public illisible pour {} : {}", schema, ex.getMessage());
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public LaboratoirePublicDto trouverPublicParId(Long id) {
        Laboratoire laboratoire = exigerLaboratoireActif(id);
        return enrichirCatalogue(toPublicDto(laboratoire), laboratoire.getNomSchema());
    }

    public List<AnalysePubliqueDto> listerAnalysesPubliques(Long laboratoireId) {
        Laboratoire lab = tenantExecutor.inCentral(() -> exigerLaboratoireActif(laboratoireId));
        return tenantExecutor.inTenant(lab.getNomSchema(), () -> {
            List<Essai> essais = essaiRepository.findActifsAvecDomaine();
            if (essais.isEmpty()) {
                return List.<AnalysePubliqueDto>of();
            }
            List<Long> essaiIds = essais.stream().map(Essai::getId).toList();
            Map<Long, List<ExigenceEchantillon>> exigencesParEssai =
                    exigenceEchantillonRepository.findByEssai_IdIn(essaiIds).stream()
                            .collect(Collectors.groupingBy(x -> x.getEssai().getId()));
            return essais.stream()
                    .map(essai -> toAnalysePubliqueDto(
                            essai, exigencesParEssai.getOrDefault(essai.getId(), List.of())))
                    .toList();
        });
    }

    private Laboratoire exigerLaboratoireActif(Long id) {
        Laboratoire lab = laboratoireRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Laboratoire", "id", id));
        if (!STATUT_ACTIF.equals(lab.getStatut()) || !laboratoireRepository.aPersonnelActif(id)) {
            throw new ResourceNotFoundException("Laboratoire", "id", id);
        }
        return lab;
    }

    /**
     * Agrégat public de la landing : rôles et laboratoires lus en base centrale,
     * statuts de demande issus de l'enum métier (même source que le module
     * demande).
     */
    @Transactional(readOnly = true)
    public LandingPublicDto obtenirLandingPublic() {
        List<RolePublicDto> roles = roleRepository.findAllByOrderByIdAsc().stream()
                .map(this::toRolePublicDto)
                .toList();
        List<LaboratoirePublicDto> laboratoires = listerLaboratoiresPublics();
        List<String> statutsDemande = Arrays.stream(StatutDemande.values())
                .map(Enum::name)
                .toList();

        return LandingPublicDto.builder()
                .statistiques(LandingStatistiquesDto.builder()
                        .nombreRoles(roles.size())
                        .nombreLaboratoiresActifs(laboratoires.size())
                        .nombreStatutsDemande(statutsDemande.size())
                        .nombreAnalyses(laboratoires.stream()
                                .mapToLong(l -> l.getNombreAnalyses() == null ? 0 : l.getNombreAnalyses()).sum())
                        .nombreVilles(laboratoires.stream().map(LaboratoirePublicDto::getVille)
                                .filter(v -> v != null && !v.isBlank())
                                .map(v -> v.trim().toLowerCase(java.util.Locale.ROOT)).distinct().count())
                        .nombreDomaines(laboratoires.stream()
                                .flatMap(l -> l.getDomaines() == null ? java.util.stream.Stream.<String>empty() : l.getDomaines().stream())
                                .distinct().count())
                        .build())
                .roles(roles)
                .laboratoires(laboratoires)
                .statutsDemande(statutsDemande)
                .build();
    }

    @Transactional(readOnly = true)
    public LaboratoirePublicDto trouverPublicParCode(String code) {
        Laboratoire laboratoire = laboratoireRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Laboratoire", "code", code));
        if (!STATUT_ACTIF.equals(laboratoire.getStatut()) || !laboratoireRepository.aPersonnelActif(laboratoire.getId())) {
            throw new UnauthorizedTenantException("Le laboratoire '" + code + "' n'est pas sélectionnable");
        }
        return toPublicDto(laboratoire);
    }

    @Transactional(readOnly = true)
    public LaboratoireDto trouverParCode(String code) {
        return toDto(laboratoireRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Laboratoire", "code", code)));
    }

    @Transactional(readOnly = true)
    public Page<LaboratoireDto> listerLaboratoires(Pageable pageable) {
        return rechercherLaboratoires(null, null, null,
                pageable.getPageNumber(), pageable.getPageSize(), "dateCreation", "desc");
    }

    @Transactional(readOnly = true)
    public Page<LaboratoireDto> rechercherLaboratoires(String recherche, String statut, String ville,
            int page, int size, String tri, String ordre) {
        String statutNormalise = normaliserStatut(statut);
        Page<Laboratoire> resultat = laboratoireRepository.rechercher(
                echapperLike(texte(recherche)),
                statutNormalise,
                texte(ville),
                pageDemandee(page, size, tri, ordre));
        Map<Long, Utilisateur> administrateurs = chargerAdministrateurs(resultat.getContent());
        return resultat.map(laboratoire -> toDto(laboratoire, administrateurs.get(laboratoire.getId())));
    }

    @Transactional(readOnly = true)
    public List<LaboratoireDto> listerPourExport(String recherche, String statut, String ville, boolean tous) {
        List<Laboratoire> laboratoires = tous
                ? laboratoireRepository.findAll(Sort.by(Sort.Direction.ASC, "raisonSociale"))
                : laboratoireRepository.rechercherListe(
                        echapperLike(texte(recherche)),
                        normaliserStatut(statut),
                        texte(ville),
                        Sort.by(Sort.Direction.ASC, "raisonSociale"));
        Map<Long, Utilisateur> administrateurs = chargerAdministrateurs(laboratoires);
        return laboratoires.stream()
                .map(laboratoire -> toDto(laboratoire, administrateurs.get(laboratoire.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> listerVilles() {
        return laboratoireRepository.findVillesDistinctes();
    }

    @Transactional(readOnly = true)
    public StatistiquesPlateformeDto statistiques() {
        long enAttente = demandeIntegrationRepository.countByStatut(StatutIntegration.EN_ATTENTE.name());
        return StatistiquesPlateformeDto.builder()
                .totalLaboratoires(laboratoireRepository.count())
                .laboratoiresActifs(laboratoireRepository.countByStatut(STATUT_ACTIF))
                .laboratoiresDesactives(laboratoireRepository.countByStatut(STATUT_DESACTIVE))
                .demandesEnAttente(enAttente)
                .totalDemandes(demandeIntegrationRepository.count())
                .build();
    }

    @Transactional
    public LaboratoireDto modifierLaboratoire(Long id, ModifierLaboratoireRequest request, String acteurEmail) {
        Laboratoire labo = chargerLaboratoire(id);
        String email = texte(request.getEmail());
        if (email != null && laboratoireRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new BusinessRuleException("EMAIL_LABORATOIRE_DEJA_UTILISE",
                    "Cette adresse e-mail est déjà utilisée par un autre laboratoire");
        }
        String ice = texte(request.getIce());
        if (ice != null && laboratoireRepository.existsByIceAndIdNot(ice, id)) {
            throw new BusinessRuleException("ICE_DEJA_UTILISE",
                    "Cet identifiant ICE est déjà associé à un autre laboratoire");
        }
        if (request.getLatitude() != null ^ request.getLongitude() != null) {
            throw new BusinessRuleException("COORDONNEES_INCOMPLETES",
                    "La latitude et la longitude doivent être renseignées ensemble");
        }

        // Capture valeur avant pour audit
        String valeurAvant = snapshotLaboratoire(labo);

        labo.setRaisonSociale(request.getNom().trim());
        labo.setIce(ice);
        labo.setTypeLaboratoire(texte(request.getTypeLaboratoire()));
        labo.setAdresse(texte(request.getAdresse()));
        labo.setVille(texte(request.getVille()));
        labo.setRegion(texte(request.getRegion()));
        labo.setPays(texte(request.getPays()));
        labo.setCodePostal(texte(request.getCodePostal()));
        labo.setTelephone(texte(request.getTelephone()));
        labo.setEmail(email);
        labo.setSiteWeb(texte(request.getSiteWeb()));
        labo.setLatitude(request.getLatitude());
        labo.setLongitude(request.getLongitude());
        labo = laboratoireRepository.save(labo);
        
        // Audit
        String valeurApres = snapshotLaboratoire(labo);
        journalAuditService.enregistrer(
                "MODIFIER_LABORATOIRE",
                "Laboratoire",
                id,
                acteurEmail,
                valeurAvant,
                valeurApres,
                null,
                id
        );
        
        log.info("Laboratoire modifié : id={}, code={}, acteur={}", labo.getId(), labo.getCode(), acteurEmail);
        return toDto(labo);
    }

    @Transactional
    public LaboratoireDto modifierAdministrateur(Long laboratoireId, ModifierAdministrateurLaboratoireRequest request, String acteurEmail) {
        Laboratoire labo = chargerLaboratoire(laboratoireId);
        Utilisateur admin = utilisateurRepository.findById(request.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur", "id", request.getId()));
        if (admin.getLaboratoire() == null || !laboratoireId.equals(admin.getLaboratoire().getId())) {
            throw new BusinessRuleException("ADMINISTRATEUR_HORS_LABORATOIRE",
                    "Cet administrateur n'est pas rattaché à ce laboratoire");
        }
        if (admin.getRole() == null
                || !RoleUtilisateur.ADMINISTRATEUR.name().equals(admin.getRole().getCode())) {
            throw new BusinessRuleException("ROLE_NON_MODIFIABLE",
                    "Seul le compte administrateur du laboratoire peut être modifié ici");
        }

        String valeurAvant = snapshotAdministrateur(admin);

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (!email.equalsIgnoreCase(admin.getEmail()) && utilisateurRepository.existsByEmail(email)) {
            throw new BusinessRuleException("EMAIL_ADMIN_DEJA_UTILISE",
                    "Cette adresse e-mail est déjà associée à un compte");
        }

        admin.setNom(request.getNom().trim());
        admin.setPrenom(request.getPrenom().trim());
        admin.setEmail(email);
        admin.setTelephone(texte(request.getTelephone()));
        admin.setFonction(texte(request.getFonction()));
        admin.setCin(texte(request.getCin()));
        utilisateurRepository.save(admin);
        
        String valeurApres = snapshotAdministrateur(admin);
        journalAuditService.enregistrer(
                "MODIFIER_ADMINISTRATE_LABORATOIRE",
                "Utilisateur",
                admin.getId(),
                acteurEmail,
                valeurAvant,
                valeurApres,
                null,
                labo.getId()
        );
        
        log.info("Administrateur de laboratoire modifié : userId={}, labo={}, acteur={}", admin.getId(), labo.getCode(), acteurEmail);
        return toDto(labo, admin);
    }

    /**
     * Suspend l'accès au laboratoire sans supprimer son schéma ni ses données.
     * Les comptes restent en base : l'intercepteur de tenant et la connexion
     * refusent l'accès tant que le statut n'est pas ACTIF.
     */
    @Transactional
    public LaboratoireDto suspendreLaboratoire(Long id, String motif, String acteurEmail) {
        return changerStatutAvecMotif(id, StatutLabo.SUSPENDU.name(), motif, acteurEmail);
    }

    /**
     * Désactive le laboratoire sans supprimer son schéma ni ses données.
     * Les comptes restent en base : l'intercepteur de tenant et la connexion
     * refusent l'accès tant que le statut n'est pas ACTIF.
     */
    @Transactional
    public LaboratoireDto desactiverLaboratoire(Long id, String motif, String acteurEmail) {
        return changerStatutAvecMotif(id, STATUT_DESACTIVE, motif, acteurEmail);
    }

    @Transactional
    public LaboratoireDto activerLaboratoire(Long id, String acteurEmail) {
        return changerStatutAvecMotif(id, STATUT_ACTIF, null, acteurEmail);
    }

    private LaboratoireDto changerStatut(Long id, String statut) {
        Laboratoire labo = chargerLaboratoire(id);
        labo.setStatut(statut);
        labo = laboratoireRepository.save(labo);
        log.info("Statut laboratoire mis à jour : id={}, code={}, statut={}, schema={}",
                id, labo.getCode(), statut, labo.getNomSchema());
        return toDto(labo);
    }

    private LaboratoireDto changerStatutAvecMotif(Long id, String nouveauStatut, String motif, String acteurEmail) {
        if (!STATUT_ACTIF.equals(nouveauStatut) && !StringUtils.hasText(motif)) {
            throw new BusinessRuleException("MOTIF_OBLIGATOIRE",
                    "Le motif est obligatoire pour suspendre ou désactiver un laboratoire");
        }
        Laboratoire labo = chargerLaboratoire(id);
        String ancienStatut = labo.getStatut();
        String motifNormalise = StringUtils.hasText(motif) ? motif.trim() : null;
        
        // Enregistrer l'historique
        HistoriqueStatutLaboratoire historique = HistoriqueStatutLaboratoire.builder()
                .laboratoire(labo)
                .ancienStatut(ancienStatut)
                .nouveauStatut(nouveauStatut)
                .motif(motifNormalise)
                .acteurEmail(acteurEmail)
                .dateChangement(Instant.now())
                .build();
        historiqueStatutRepository.save(historique);

        String action = STATUT_ACTIF.equals(nouveauStatut)
                ? "ACTIVER_LABORATOIRE"
                : (StatutLabo.SUSPENDU.name().equals(nouveauStatut)
                ? "SUSPENDRE_LABORATOIRE"
                : "DESACTIVER_LABORATOIRE");
        journalAuditService.enregistrer(
                action,
                "Laboratoire",
                id,
                acteurEmail,
                "{\"statut\":\"" + ancienStatut + "\"}",
                "{\"statut\":\"" + nouveauStatut + "\"}",
                motifNormalise,
                id
        );
        
        // Changer le statut
        labo.setStatut(nouveauStatut);
        labo = laboratoireRepository.save(labo);
        
        log.info("Statut laboratoire mis à jour : id={}, code={}, {}->{}, acteur={}",
                id, labo.getCode(), ancienStatut, nouveauStatut, acteurEmail);
        return toDto(labo);
    }

    private Laboratoire chargerLaboratoire(Long id) {
        return laboratoireRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Laboratoire", "id", id));
    }

    private Pageable pageDemandee(int page, int size, String tri, String ordre) {
        int pageSafe = Math.max(page, 0);
        int sizeSafe = Math.min(Math.max(size, 1), 100);
        String champ = TRIS_AUTORISES.contains(tri) ? tri : "dateCreation";
        Sort.Direction direction = "asc".equalsIgnoreCase(ordre) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(pageSafe, sizeSafe, Sort.by(direction, champ));
    }

    private String normaliserStatut(String statut) {
        String valeur = texte(statut);
        if (valeur == null) {
            return null;
        }
        String normalise = valeur.toUpperCase(Locale.ROOT);
        try {
            StatutLabo.valueOf(normalise);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("STATUT_LABORATOIRE_INVALIDE",
                    "Le statut du laboratoire est invalide");
        }
        return normalise;
    }

    private Map<Long, Utilisateur> chargerAdministrateurs(List<Laboratoire> laboratoires) {
        List<Long> ids = laboratoires.stream().map(Laboratoire::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Utilisateur> parLaboratoire = new HashMap<>();
        for (Utilisateur admin : utilisateurRepository.findAdministrateursDesLaboratoires(ids)) {
            if (admin.getLaboratoire() != null) {
                parLaboratoire.putIfAbsent(admin.getLaboratoire().getId(), admin);
            }
        }
        return parLaboratoire;
    }

    private static String texte(String valeur) {
        if (!StringUtils.hasText(valeur)) {
            return null;
        }
        return valeur.trim();
    }

    private static String echapperLike(String valeur) {
        if (valeur == null) {
            return null;
        }
        return valeur.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private RolePublicDto toRolePublicDto(Role role) {
        return RolePublicDto.builder()
                .id(role.getId())
                .code(role.getCode())
                .libelle(role.getLibelle())
                .build();
    }

    private LaboratoirePublicDto toPublicDto(Laboratoire l) {
        return LaboratoirePublicDto.builder()
                .id(l.getId())
                .code(l.getCode())
                .raisonSociale(l.getRaisonSociale())
                .ville(l.getVille())
                .adresse(l.getAdresse())
                .telephone(l.getTelephone())
                .email(l.getEmail())
                .ice(l.getIce())
                .statut(l.getStatut())
                .latitude(l.getLatitude())
                .longitude(l.getLongitude())
                .horaires(l.getHoraires())
                .build();
    }

    private AnalysePubliqueDto toAnalysePubliqueDto(Essai essai, List<ExigenceEchantillon> exigences) {
        return AnalysePubliqueDto.builder()
                .id(essai.getId())
                .code(essai.getCode())
                .designation(essai.getDesignation())
                .description(essai.getDescription())
                .domaineCode(essai.getDomaine() != null ? essai.getDomaine().getCode() : null)
                .domaineLibelle(essai.getDomaine() != null ? essai.getDomaine().getLibelle() : null)
                .tarif(essai.getTarif())
                .dureeEstimee(essai.getDureeEstimee())
                .exigences(exigences.stream()
                        .map(ex -> ExigencePubliqueDto.builder()
                                .nature(ex.getNature())
                                .etatConservation(ex.getEtatConservation())
                                .quantiteMinimale(ex.getQuantiteMinimale())
                                .unite(ex.getUnite())
                                .build())
                        .toList())
                .build();
    }

    private LaboratoireDto toDto(Laboratoire laboratoire) {
        return toDto(laboratoire, administrateurUnique(laboratoire.getId()));
    }

    private Utilisateur administrateurUnique(Long laboratoireId) {
        if (laboratoireId == null) {
            return null;
        }
        return utilisateurRepository.findAdministrateursDesLaboratoires(List.of(laboratoireId))
                .stream()
                .findFirst()
                .orElse(null);
    }

    private LaboratoireDto toDto(Laboratoire l, Utilisateur admin) {
        return LaboratoireDto.builder()
                .id(l.getId())
                .code(l.getCode())
                .nom(l.getRaisonSociale())
                .schemaName(l.getNomSchema())
                .adresse(l.getAdresse())
                .ville(l.getVille())
                .region(l.getRegion())
                .pays(l.getPays())
                .codePostal(l.getCodePostal())
                .ice(l.getIce())
                .typeLaboratoire(l.getTypeLaboratoire())
                .typesLaboratoire(extraireTypes(l.getTypeLaboratoire()))
                .telephone(l.getTelephone())
                .emailContact(l.getEmail())
                .siteWeb(l.getSiteWeb())
                .latitude(l.getLatitude())
                .longitude(l.getLongitude())
                .statut(l.getStatut())
                .actif(STATUT_ACTIF.equals(l.getStatut()))
                .dateCreation(l.getDateCreation())
                .administrateur(admin == null ? null : toAdminDto(admin))
                .build();
    }

    private AdministrateurLaboratoireDto toAdminDto(Utilisateur admin) {
        return AdministrateurLaboratoireDto.builder()
                .id(admin.getId())
                .nom(admin.getNom())
                .prenom(admin.getPrenom())
                .nomComplet(admin.getNomComplet())
                .email(admin.getEmail())
                .telephone(admin.getTelephone())
                .fonction(admin.getFonction())
                .cin(admin.getCin())
                .actif(admin.isActif())
                .build();
    }

    @Transactional(readOnly = true)
    public List<HistoriqueStatutDto> historiqueStatut(Long laboratoireId) {
        if (!laboratoireRepository.existsById(laboratoireId)) {
            throw new ResourceNotFoundException("Laboratoire", "id", laboratoireId);
        }
        return historiqueStatutRepository.findByLaboratoire_IdOrderByDateChangementDesc(laboratoireId).stream()
                .map(ligne -> new HistoriqueStatutDto(
                        ligne.getId(),
                        ligne.getAncienStatut(),
                        ligne.getNouveauStatut(),
                        ligne.getMotif(),
                        ligne.getActeurEmail(),
                        ligne.getDateChangement()))
                .toList();
    }

    private static List<String> extraireTypes(String brut) {
        if (!StringUtils.hasText(brut)) {
            return List.of();
        }
        return Arrays.stream(brut.split("\\s*,\\s*"))
                .filter(StringUtils::hasText)
                .toList();
    }

    private String snapshotLaboratoire(Laboratoire labo) {
        Map<String, Object> valeurs = new HashMap<>();
        valeurs.put("id", labo.getId());
        valeurs.put("code", labo.getCode());
        valeurs.put("nom", labo.getRaisonSociale());
        valeurs.put("ice", labo.getIce());
        valeurs.put("ville", labo.getVille());
        valeurs.put("email", labo.getEmail());
        valeurs.put("telephone", labo.getTelephone());
        valeurs.put("statut", labo.getStatut());
        valeurs.put("schema", labo.getNomSchema());
        return mapperToAuditJson(valeurs);
    }

    private String snapshotAdministrateur(Utilisateur admin) {
        Map<String, Object> valeurs = new HashMap<>();
        valeurs.put("id", admin.getId());
        valeurs.put("nom", admin.getNom());
        valeurs.put("prenom", admin.getPrenom());
        valeurs.put("email", admin.getEmail());
        valeurs.put("telephone", admin.getTelephone());
        valeurs.put("fonction", admin.getFonction());
        valeurs.put("cin", admin.getCin());
        valeurs.put("actif", admin.isActif());
        return mapperToAuditJson(valeurs);
    }

    private String mapperToAuditJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            log.error("Erreur de sérialisation pour audit : {}", ex.getMessage());
            return "{}";
        }
    }
}
