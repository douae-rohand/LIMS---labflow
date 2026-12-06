package com.backend.modules.plateforme.service;

import com.backend.common.tenant.TenantDataSourceRegistry;
import com.backend.common.tenant.TenantExecutor;
import com.backend.common.tenant.TenantProvisioner;
import com.backend.integration.minio.StockageFichierService;
import com.backend.modules.plateforme.entity.Laboratoire;
import com.backend.modules.plateforme.repository.LaboratoireRepository;
import com.backend.modules.rapport.service.RapportService;
import com.backend.modules.utilisateur.service.UtilisateurDetailsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Données de démonstration.
 * <p>
 * Au démarrage, crée les bases des laboratoires actifs qui n'en ont pas encore (migrations
 * tenant comprises). Sur une installation neuve — les bases Atlas et Nord viennent d'être créées
 * et aucun autre laboratoire n'existe — applique ensuite le jeu de démonstration complet
 * ({@code seed/demo/*.sql}, généré par {@code backend/seed/generer_seeders.py}) et crée les
 * fichiers qu'il référence (pièces jointes, documents d'intégration).
 * À chaque démarrage, les PDF manquants des rapports de démonstration ({@code *_demo.pdf}) sont
 * recomposés à partir de leur contenu figé. Une base existante n'est jamais modifiée.
 */
@Slf4j
@Component
@Order(100)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo-seed", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder implements ApplicationRunner {

    private static final String STATUT_ACTIF = "ACTIF";
    private static final List<String> SCHEMAS_DEMO = List.of("lims_atlas", "lims_nord");

    private final LaboratoireRepository laboratoireRepository;
    private final TenantProvisioner tenantProvisioner;
    private final TenantDataSourceRegistry registry;
    private final TenantExecutor tenantExecutor;
    private final RapportService rapportService;
    private final StockageFichierService stockageFichierService;
    private final UtilisateurDetailsService utilisateurDetailsService;

    @Override
    public void run(ApplicationArguments args) {
        Set<String> crees = new HashSet<>();
        for (Laboratoire laboratoire : laboratoireRepository.findByStatutOrderByRaisonSocialeAsc(STATUT_ACTIF)) {
            try {
                tenantProvisioner.provisionner(laboratoire);
                crees.add(laboratoire.getNomSchema());
            } catch (Exception ex) {
                // Si le schéma existe déjà, c'est normal en développement : on log en WARN
                if (ex.getMessage() != null && ex.getMessage().contains("existe déjà")) {
                    log.warn("Provisionnement du laboratoire '{}' ignoré : le schéma existe déjà",
                            laboratoire.getCode());
                } else {
                    log.error("Provisionnement du laboratoire '{}' impossible",
                            laboratoire.getCode(), ex);
                }
            }
        }
        if (crees.containsAll(SCHEMAS_DEMO) && installationNeuve()) {
            semer();
        }
        completerPdfRapports();
    }

    /** Seuls les deux laboratoires de démonstration existent : aucune donnée réelle à écraser. */
    private boolean installationNeuve() {
        Integer autres = new JdbcTemplate(registry.getCentral()).queryForObject(
                "SELECT COUNT(*) FROM laboratoire WHERE code NOT IN ('atlas', 'nord')", Integer.class);
        return autres != null && autres == 0;
    }

    private void semer() {
        log.info("Base neuve : application du jeu de démonstration (seed/demo).");
        try {
            executer("central", registry.getCentral());
            for (String schema : SCHEMAS_DEMO) {
                executer(schema, registry.resolve(schema));
            }
        } catch (Exception ex) {
            log.error("Jeu de démonstration non appliqué : {}", ex.getMessage(), ex);
            return;
        }
        int fichiers = 0;
        JdbcTemplate central = new JdbcTemplate(registry.getCentral());
        for (String chemin : central.queryForList(
                "SELECT chemin_stockage FROM document_integration", String.class)) {
            fichiers += creerPdfSimple(chemin, "Document d'intégration");
        }
        for (String schema : SCHEMAS_DEMO) {
            JdbcTemplate tenant = new JdbcTemplate(registry.resolve(schema));
            for (Map<String, Object> pj : tenant.queryForList(
                    "SELECT cle_objet, nom_fichier FROM piece_jointe WHERE cle_objet IS NOT NULL")) {
                fichiers += creerPdfSimple((String) pj.get("cle_objet"), (String) pj.get("nom_fichier"));
            }
        }
        log.info("Jeu de démonstration appliqué : {} fichiers créés.", fichiers);
    }

    /**
     * PDF des rapports de démonstration absents du stockage, recomposés comme une copie signée.
     * La recomposition lit le laboratoire de l'utilisateur connecté : elle s'exécute au nom du
     * responsable du laboratoire, le temps de l'opération.
     */
    private void completerPdfRapports() {
        JdbcTemplate central = new JdbcTemplate(registry.getCentral());
        for (String schema : SCHEMAS_DEMO) {
            List<Map<String, Object>> manquants;
            List<String> responsables;
            try {
                responsables = central.queryForList(
                        "SELECT u.email FROM utilisateur u JOIN role r ON r.id_role = u.role_id "
                                + "JOIN laboratoire l ON l.id_laboratoire = u.laboratoire_id "
                                + "WHERE l.nom_schema = ? AND r.code = 'RESPONSABLE' "
                                + "ORDER BY u.actif DESC, u.id_utilisateur LIMIT 1", String.class, schema);
                manquants = new JdbcTemplate(registry.resolve(schema)).queryForList(
                                "SELECT id_rapport, cle_pdf FROM rapport WHERE cle_pdf LIKE '%_demo.pdf'").stream()
                        .filter(r -> !existe((String) r.get("cle_pdf")))
                        .toList();
            } catch (Exception ex) {
                continue; // laboratoire absent ou base non provisionnée
            }
            if (manquants.isEmpty() || responsables.isEmpty()) {
                continue;
            }
            UserDetails responsable = utilisateurDetailsService.loadUserByUsername(responsables.get(0));
            Authentication avant = SecurityContextHolder.getContext().getAuthentication();
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(responsable, null, responsable.getAuthorities()));
            int crees = 0;
            try {
                for (Map<String, Object> rapport : manquants) {
                    crees += creerPdfRapport(schema, ((Number) rapport.get("id_rapport")).longValue(),
                            (String) rapport.get("cle_pdf"));
                }
            } finally {
                SecurityContextHolder.getContext().setAuthentication(avant);
            }
            log.info("{} PDF de rapports de démonstration créés ({}).", crees, schema);
        }
    }

    private void executer(String nom, DataSource dataSource) {
        ResourceDatabasePopulator script = new ResourceDatabasePopulator(
                new ClassPathResource("seed/demo/" + nom + ".sql"));
        script.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        // Une seule connexion pour tout le script : les variables @lab_* et @sa restent définies.
        script.execute(dataSource);
        log.info("Jeu de démonstration « {} » appliqué.", nom);
    }

    /** PDF du rapport recomposé à partir de son contenu figé, comme une copie signée. */
    private int creerPdfRapport(String schema, long rapportId, String cle) {
        if (existe(cle)) {
            return 0;
        }
        try {
            byte[] pdf = tenantExecutor.inTenant(schema, () -> rapportService.telecharger(rapportId).contenu());
            stockageFichierService.televerser(cle, new ByteArrayInputStream(pdf), pdf.length, "application/pdf");
            return 1;
        } catch (Exception ex) {
            // Pas de fichier de remplacement : nouvel essai au prochain démarrage.
            log.warn("PDF du rapport {} ({}) non recomposé : {}", rapportId, schema, ex.getMessage(), ex);
            return 0;
        }
    }

    private int creerPdfSimple(String cle, String titre) {
        if (cle == null || existe(cle)) {
            return 0;
        }
        byte[] pdf = pdfSimple(titre == null ? cle : titre);
        stockageFichierService.televerser(cle, new ByteArrayInputStream(pdf), pdf.length, "application/pdf");
        return 1;
    }

    private boolean existe(String cle) {
        return Files.exists(stockageFichierService.cheminAbsolu(cle));
    }

    /** PDF d'une page : « LabFlow - document de démonstration » et un titre. */
    static byte[] pdfSimple(String titre) {
        String texte = titre.replaceAll("[^A-Za-z0-9 ._'-]", " ").replace("'", " ");
        String contenu = "BT /F1 18 Tf 72 720 Td (LabFlow - document de demonstration) Tj 0 -30 Td /F1 12 Tf ("
                + texte + ") Tj ET";
        String pdf = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
                + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
                + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Contents 4 0 R"
                + "/Resources<</Font<</F1 5 0 R>>>>>>endobj\n"
                + "4 0 obj<</Length " + contenu.length() + ">>stream\n" + contenu + "\nendstream endobj\n"
                + "5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF";
        return pdf.getBytes(StandardCharsets.US_ASCII);
    }
}
