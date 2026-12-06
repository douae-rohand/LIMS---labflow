package com.backend.modules.plateforme.service;

import com.backend.common.tenant.TenantExecutor;
import com.backend.integration.minio.StockageFichierService;
import com.backend.integration.sendgrid.SendGridMailClient;
import com.backend.integration.smtp.SmtpMailClient;
import com.backend.modules.plateforme.dto.TableauBordDto;
import com.backend.modules.plateforme.dto.TableauBordDto.ActiviteLaboratoire;
import com.backend.modules.plateforme.dto.TableauBordDto.AlerteIntegration;
import com.backend.modules.plateforme.dto.TableauBordDto.EtatService;
import com.backend.modules.plateforme.dto.TableauBordDto.PointSerie;
import com.backend.modules.plateforme.entity.DemandeIntegration;
import com.backend.modules.plateforme.entity.Laboratoire;
import com.backend.modules.plateforme.repository.DemandeIntegrationRepository;
import com.backend.modules.plateforme.repository.LaboratoireRepository;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Slf4j
@Service
public class TableauBordService {

    static final String MESSAGE_N8N =
            "Les échecs de workflows n8n ne sont pas enregistrés : l'envoi du webhook journalise l'erreur sans la conserver. Aucune alerte n'est calculée.";

    /** Au-delà, le tableau servi est recalculé en arrière-plan ; la valeur connue reste affichée. */
    private static final Duration CACHE = Duration.ofSeconds(45);
    /** Lecture d'un laboratoire : la requête elle-même est limitée à 2 s (setQueryTimeout). */
    private static final Duration TIMEOUT_TENANT = Duration.ofSeconds(8);
    /** Les sondes des services externes ne sont relancées qu'à cette fréquence. */
    private static final Duration CACHE_SONDES = Duration.ofMinutes(5);
    /** Attente maximale des sondes pendant un calcul : au-delà, le dernier état connu est affiché. */
    private static final Duration ATTENTE_SONDES = Duration.ofMillis(1500);
    static final String ETAT_VERIFICATION = "VERIFICATION";
    private static final int SEUIL_JOURS = 7;
    private static final Pattern SCHEMA = Pattern.compile("lims_[a-z0-9_]+");
    private static final String SQL_AGREGAT = """
            SELECT cle, nb, texte FROM (
                SELECT 'TOTAL' AS cle, COUNT(*) AS nb, '' AS texte FROM demande
                UNION ALL
                SELECT CONCAT('STATUT:', statut), COUNT(*), '' FROM demande GROUP BY statut
                UNION ALL
                SELECT CONCAT('DOMAINE:', d.code), COUNT(DISTINCT le.demande_id), ''
                FROM domaine d
                LEFT JOIN essai e ON e.domaine_id = d.id_domaine
                LEFT JOIN ligne_essai le ON le.essai_id = e.id_essai
                GROUP BY d.code
                UNION ALL
                SELECT CONCAT('MOIS:', DATE_FORMAT(date_soumission, '%Y-%m')), COUNT(*), ''
                FROM demande
                WHERE date_soumission IS NOT NULL
                  AND date_soumission >= DATE_SUB(UTC_TIMESTAMP(), INTERVAL 12 MONTH)
                GROUP BY DATE_FORMAT(date_soumission, '%Y-%m')
                UNION ALL
                SELECT 'TAILLE', IFNULL(SUM(data_length + index_length), 0), ''
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                UNION ALL
                SELECT 'VERSION', IFNULL(MAX(installed_rank), 0),
                       IFNULL(SUBSTRING_INDEX(GROUP_CONCAT(version ORDER BY installed_rank DESC SEPARATOR ','), ',', 1), '')
                FROM flyway_schema_history
                WHERE success = 1
            ) agregat
            """;

    private final UtilisateurRepository utilisateurRepository;
    private final LaboratoireRepository laboratoireRepository;
    private final DemandeIntegrationRepository demandeIntegrationRepository;
    private final TenantExecutor tenantExecutor;
    private final JdbcTemplate jdbcTemplate;
    private final SendGridMailClient sendGridMailClient;
    private final SmtpMailClient smtpMailClient;
    private final StockageFichierService stockageFichierService;
    private final String n8nBaseUrl;
    /** Lectures des laboratoires. */
    private final ExecutorService executants = Executors.newFixedThreadPool(4, fil("tableau-bord"));
    /** Sondes des services : pool distinct, une sonde lente ne retarde pas les laboratoires. */
    private final ExecutorService sondes = Executors.newFixedThreadPool(5, fil("tableau-bord-sonde"));
    /** Recalcul du tableau en arrière-plan, un seul à la fois. */
    private final ExecutorService reconstruction = Executors.newSingleThreadExecutor(fil("tableau-bord-cache"));
    private final AtomicBoolean reconstructionEnCours = new AtomicBoolean();
    private final AtomicBoolean sondesEnCours = new AtomicBoolean();
    private final Map<String, String> etatsServices = new ConcurrentHashMap<>();
    private volatile Instant sondesJusqua = Instant.EPOCH;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final Object verrou = new Object();
    private volatile Instant cacheJusqua;
    private volatile TableauBordDto cache;

    public TableauBordService(
            UtilisateurRepository utilisateurRepository,
            LaboratoireRepository laboratoireRepository,
            DemandeIntegrationRepository demandeIntegrationRepository,
            TenantExecutor tenantExecutor,
            JdbcTemplate jdbcTemplate,
            SendGridMailClient sendGridMailClient,
            SmtpMailClient smtpMailClient,
            StockageFichierService stockageFichierService,
            @Value("${n8n.webhook-base-url:}") String n8nBaseUrl) {
        this.utilisateurRepository = utilisateurRepository;
        this.laboratoireRepository = laboratoireRepository;
        this.demandeIntegrationRepository = demandeIntegrationRepository;
        this.tenantExecutor = tenantExecutor;
        this.jdbcTemplate = jdbcTemplate;
        this.sendGridMailClient = sendGridMailClient;
        this.smtpMailClient = smtpMailClient;
        this.stockageFichierService = stockageFichierService;
        this.n8nBaseUrl = n8nBaseUrl;
    }

    @PreDestroy
    void fermer() {
        executants.shutdownNow();
        sondes.shutdownNow();
        reconstruction.shutdownNow();
    }

    private static java.util.concurrent.ThreadFactory fil(String nom) {
        return runnable -> {
            Thread fil = new Thread(runnable, nom);
            fil.setDaemon(true);
            return fil;
        };
    }

    /** Prépare le tableau dès le démarrage : le premier affichage après la connexion ne le calcule pas. */
    @EventListener(ApplicationReadyEvent.class)
    void prechauffer() {
        rafraichirEnArrierePlan();
    }

    /**
     * Tableau du Super Administrateur. Une valeur déjà calculée est rendue tout de suite, même périmée :
     * elle est alors recalculée en arrière-plan. Seul un tout premier appel attend le calcul.
     *
     * @param forcer vrai pour le bouton « Actualiser » : recalcul immédiat, attendu par l'appelant
     */
    public TableauBordDto obtenir(boolean forcer) {
        TableauBordDto courant = cache;
        if (courant != null && !forcer) {
            if (cacheJusqua == null || Instant.now().isAfter(cacheJusqua)) {
                rafraichirEnArrierePlan();
            }
            return courant;
        }
        synchronized (verrou) {
            courant = cache;
            if (courant != null && !forcer && cacheJusqua != null && Instant.now().isBefore(cacheJusqua)) {
                return courant;
            }
            return reconstruire();
        }
    }

    public TableauBordDto obtenir() {
        return obtenir(false);
    }

    private TableauBordDto reconstruire() {
        TableauBordDto construit = construire();
        cache = construit;
        cacheJusqua = Instant.now().plus(CACHE);
        return construit;
    }

    private void rafraichirEnArrierePlan() {
        if (!reconstructionEnCours.compareAndSet(false, true)) {
            return;
        }
        try {
            reconstruction.execute(() -> {
                try {
                    synchronized (verrou) {
                        reconstruire();
                    }
                } catch (RuntimeException ex) {
                    log.warn("Tableau de bord non recalculé : {}", ex.getMessage());
                } finally {
                    reconstructionEnCours.set(false);
                }
            });
        } catch (RuntimeException ex) {
            reconstructionEnCours.set(false);
        }
    }

    private TableauBordDto construire() {
        long actifs = utilisateurRepository.countByActifTrue();
        List<PointSerie> inscriptions = inscriptions();
        List<AlerteIntegration> alertes = alertesIntegration();
        List<Laboratoire> laboratoires = laboratoireRepository.findAll();
        Map<Long, Long> comptes = comptesUtilisateurs();
        List<CompletableFuture<Agregat>> taches = laboratoires.stream()
                .map(laboratoire -> {
                    long utilisateurs = comptes.getOrDefault(laboratoire.getId(), 0L);
                    if (!"ACTIF".equals(laboratoire.getStatut())) {
                        return CompletableFuture.completedFuture(new Agregat(exclu(laboratoire, utilisateurs), Map.of()));
                    }
                    return CompletableFuture
                            .supplyAsync(() -> agreger(laboratoire, utilisateurs), executants)
                            .orTimeout(TIMEOUT_TENANT.toSeconds(), TimeUnit.SECONDS)
                            .exceptionally(ex -> new Agregat(inaccessible(laboratoire, utilisateurs), null));
                })
                .toList();
        List<ActiviteLaboratoire> activites = new ArrayList<>();
        Map<String, Long> domaines = new LinkedHashMap<>();
        long total = 0;
        int indisponibles = 0;
        int exclus = 0;
        for (CompletableFuture<Agregat> tache : taches) {
            Agregat agregat = tache.join();
            activites.add(agregat.activite());
            if ("EXCLU".equals(agregat.activite().couverture())) {
                exclus++;
                continue;
            }
            if (agregat.domaines() == null || agregat.activite().indisponible()) {
                indisponibles++;
                continue;
            }
            if (agregat.activite().nombre() != null) {
                total += agregat.activite().nombre();
            }
            agregat.domaines().forEach((code, nombre) -> domaines.merge(code, nombre, Long::sum));
        }
        activites.sort(Comparator.comparing(ActiviteLaboratoire::nom, Comparator.nullsLast(String::compareToIgnoreCase)));
        List<PointSerie> repartition = domaines.entrySet().stream()
                .map(entree -> new PointSerie(entree.getKey(), entree.getValue()))
                .sorted(Comparator.comparingLong(PointSerie::nombre).reversed())
                .toList();
        return new TableauBordDto(
                actifs,
                total,
                indisponibles,
                exclus,
                inscriptions,
                activites,
                repartition,
                alertes,
                MESSAGE_N8N,
                services(),
                Instant.now());
    }

    private Agregat agreger(Laboratoire laboratoire, long utilisateurs) {
        if (!schemaValide(laboratoire.getNomSchema())) {
            return new Agregat(inaccessible(laboratoire, utilisateurs), null);
        }
        try {
            Lecture lecture = tenantExecutor.inTenant(laboratoire.getNomSchema(), this::lireAgregat);
            Long total = lecture.nombres().get("TOTAL");
            if (total == null) {
                return new Agregat(inaccessible(laboratoire, utilisateurs), null);
            }
            Map<String, Long> domaines = new LinkedHashMap<>();
            List<PointSerie> statuts = new ArrayList<>();
            List<PointSerie> mois = new ArrayList<>();
            lecture.nombres().forEach((cle, nombre) -> {
                if (cle == null) {
                    return;
                }
                if (cle.startsWith("DOMAINE:")) {
                    domaines.put(cle.substring("DOMAINE:".length()), nombre);
                } else if (cle.startsWith("STATUT:")) {
                    statuts.add(new PointSerie(cle.substring("STATUT:".length()), nombre));
                } else if (cle.startsWith("MOIS:")) {
                    mois.add(new PointSerie(cle.substring("MOIS:".length()), nombre));
                }
            });
            mois.sort(Comparator.comparing(PointSerie::cle));
            long cloturees = statuts.stream()
                    .filter(point -> "TERMINEE".equals(point.cle()))
                    .mapToLong(PointSerie::nombre)
                    .sum();
            // Taux de clôture des demandes prises en charge : refusées et annulées ne comptent pas.
            long arretees = statuts.stream()
                    .filter(point -> "REFUSEE".equals(point.cle()) || "ANNULEE".equals(point.cle()))
                    .mapToLong(PointSerie::nombre)
                    .sum();
            long prisesEnCharge = total - arretees;
            Integer taux = prisesEnCharge <= 0 ? null : (int) Math.round(cloturees * 100.0 / prisesEnCharge);
            Long taille = lecture.nombres().get("TAILLE");
            return new Agregat(new ActiviteLaboratoire(
                    laboratoire.getId(),
                    laboratoire.getRaisonSociale(),
                    laboratoire.getStatut(),
                    "INCLUS",
                    total,
                    statuts,
                    utilisateurs,
                    taux,
                    taille,
                    StringUtils.hasText(lecture.version()) ? lecture.version() : null,
                    "présent",
                    mois,
                    false), domaines);
        } catch (RuntimeException ex) {
            log.warn("Agrégat indisponible pour le laboratoire {} : {}", laboratoire.getId(), ex.getMessage());
            return new Agregat(inaccessible(laboratoire, utilisateurs), null);
        }
    }

    private Lecture lireAgregat() {
        return jdbcTemplate.execute((Connection connection) -> {
            Map<String, Long> compteurs = new LinkedHashMap<>();
            String version = null;
            try (PreparedStatement statement = connection.prepareStatement(SQL_AGREGAT)) {
                statement.setQueryTimeout(2);
                try (ResultSet lignes = statement.executeQuery()) {
                    while (lignes.next()) {
                        String cle = lignes.getString(1);
                        compteurs.put(cle, lignes.getLong(2));
                        if ("VERSION".equals(cle)) {
                            version = lignes.getString(3);
                        }
                    }
                }
            }
            return new Lecture(compteurs, version);
        });
    }

    private Map<Long, Long> comptesUtilisateurs() {
        Map<Long, Long> comptes = new LinkedHashMap<>();
        for (Object[] ligne : utilisateurRepository.compterParLaboratoire()) {
            if (ligne[0] instanceof Number id && ligne[1] instanceof Number nombre) {
                comptes.put(id.longValue(), nombre.longValue());
            }
        }
        return comptes;
    }

    private ActiviteLaboratoire exclu(Laboratoire laboratoire, long utilisateurs) {
        return new ActiviteLaboratoire(
                laboratoire.getId(), laboratoire.getRaisonSociale(), laboratoire.getStatut(),
                "EXCLU", null, List.of(), utilisateurs, null, null, null, "non interrogé", List.of(), false);
    }

    private ActiviteLaboratoire inaccessible(Laboratoire laboratoire, long utilisateurs) {
        return new ActiviteLaboratoire(
                laboratoire.getId(), laboratoire.getRaisonSociale(), laboratoire.getStatut(),
                "INACCESSIBLE", null, List.of(), utilisateurs, null, null, null, "inaccessible", List.of(), true);
    }

    private record Lecture(Map<String, Long> nombres, String version) {}

    private List<PointSerie> inscriptions() {
        Instant depuis = LocalDate.now(ZoneOffset.UTC).minusMonths(11).withDayOfMonth(1)
                .atStartOfDay().toInstant(ZoneOffset.UTC);
        return tenantExecutor.inCentral(() -> jdbcTemplate.query("""
                SELECT DATE_FORMAT(date_creation, '%Y-%m') AS mois, COUNT(*) AS nb
                FROM laboratoire
                WHERE date_creation >= ?
                GROUP BY DATE_FORMAT(date_creation, '%Y-%m')
                ORDER BY mois
                """, (ligne, numero) -> new PointSerie(ligne.getString(1), ligne.getLong(2)), java.sql.Timestamp.from(depuis)));
    }

    private List<AlerteIntegration> alertesIntegration() {
        Instant seuil = Instant.now().minus(SEUIL_JOURS, ChronoUnit.DAYS);
        return demandeIntegrationRepository
                .trouverAnciennes(seuil, PageRequest.of(0, 20))
                .stream()
                .map(this::versAlerte)
                .toList();
    }

    private AlerteIntegration versAlerte(DemandeIntegration demande) {
        long jours = demande.getDateDemande() == null
                ? SEUIL_JOURS
                : Math.max(SEUIL_JOURS, ChronoUnit.DAYS.between(demande.getDateDemande(), Instant.now()));
        String nom = StringUtils.hasText(demande.getNomLaboratoire())
                ? demande.getNomLaboratoire()
                : demande.getRaisonSociale();
        return new AlerteIntegration(demande.getNumero(), nom, jours);
    }

    /**
     * État des services. Les sondes tournent en parallèle, une seule série à la fois, et leur résultat est
     * gardé {@link #CACHE_SONDES}. Une sonde sans réponse après {@link #ATTENTE_SONDES} garde son dernier
     * état connu (ou « VERIFICATION ») et termine en arrière-plan : elle ne retarde plus l'affichage.
     */
    List<EtatService> services() {
        Map<String, Supplier<String>> sondesParService = new LinkedHashMap<>();
        sondesParService.put("Base de données", this::sonderBase);
        sondesParService.put("n8n", () -> sonderHttp(origine(n8nBaseUrl, "/healthz")));
        sondesParService.put("Stockage des fichiers", stockageFichierService::sonder);
        sondesParService.put("SendGrid", sendGridMailClient::sonder);
        sondesParService.put("SMTP", smtpMailClient::sonder);

        if (Instant.now().isAfter(sondesJusqua) && sondesEnCours.compareAndSet(false, true)) {
            List<CompletableFuture<Void>> taches = new ArrayList<>();
            try {
                sondesParService.forEach((nom, sonde) -> taches.add(CompletableFuture
                        .supplyAsync(sonde, sondes)
                        .exceptionally(ex -> "INDISPONIBLE")
                        .thenAccept(etat -> etatsServices.put(nom, etat))));
            } catch (RuntimeException ex) {
                log.warn("Sondes des services non lancées : {}", ex.getMessage());
            }
            CompletableFuture<Void> toutes = CompletableFuture.allOf(taches.toArray(CompletableFuture[]::new));
            toutes.whenComplete((resultat, erreur) -> {
                sondesJusqua = Instant.now().plus(CACHE_SONDES);
                sondesEnCours.set(false);
            });
            try {
                toutes.get(ATTENTE_SONDES.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException ex) {
                // Les sondes restantes finissent en arrière-plan ; leur état servira au prochain calcul.
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException ex) {
                log.warn("Sondes des services en erreur : {}", ex.getMessage());
            }
        }
        return sondesParService.keySet().stream()
                .map(nom -> new EtatService(nom, etatsServices.getOrDefault(nom, ETAT_VERIFICATION)))
                .toList();
    }

    private String sonderBase() {
        try {
            Integer valeur = tenantExecutor.inCentral(() -> jdbcTemplate.execute((Connection connection) -> {
                try (PreparedStatement statement = connection.prepareStatement("SELECT 1")) {
                    statement.setQueryTimeout(2);
                    try (ResultSet lignes = statement.executeQuery()) {
                        return lignes.next() ? lignes.getInt(1) : 0;
                    }
                }
            }));
            return valeur != null && valeur == 1 ? "OK" : "INDISPONIBLE";
        } catch (RuntimeException ex) {
            log.warn("Sonde base de données indisponible");
            return "INDISPONIBLE";
        }
    }

    private String sonderHttp(String url) {
        if (!StringUtils.hasText(url)) {
            return "NON_CONFIGURE";
        }
        try {
            HttpRequest requete = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            int statut = http.send(requete, HttpResponse.BodyHandlers.discarding()).statusCode();
            return statut >= 200 && statut < 300 ? "OK" : "INDISPONIBLE";
        } catch (Exception ex) {
            return "INDISPONIBLE";
        }
    }

    private static String origine(String base, String chemin) {
        if (!StringUtils.hasText(base)) {
            return null;
        }
        try {
            URI uri = URI.create(base.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            int port = uri.getPort();
            String racine = uri.getScheme() + "://" + uri.getHost() + (port > 0 ? ":" + port : "");
            return racine + chemin;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static boolean schemaValide(String nomSchema) {
        return nomSchema != null
                && SCHEMA.matcher(nomSchema).matches()
                && !"lims_central".equals(nomSchema);
    }

    private record Agregat(ActiviteLaboratoire activite, Map<String, Long> domaines) {}
}
