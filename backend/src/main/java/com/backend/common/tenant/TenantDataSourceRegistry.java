package com.backend.common.tenant;

import com.backend.common.exception.UnauthorizedTenantException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Résout et met en cache les DataSources tenant. Une clé inconnue
 * lève une exception au lieu de retomber sur le schéma central.
 */
@Slf4j
public class TenantDataSourceRegistry {

    private static final String CENTRAL_KEY = "central";

    private final DataSource centralDataSource;
    private final String centralUrl;
    private final String username;
    private final String password;
    private final String driverClassName;
    private final ReglagesPool reglages;
    private final ConcurrentHashMap<String, DataSource> cache = new ConcurrentHashMap<>();

    public TenantDataSourceRegistry(
            DataSource centralDataSource,
            String centralUrl,
            String username,
            String password,
            String driverClassName) {
        this(centralDataSource, centralUrl, username, password, driverClassName, ReglagesPool.PAR_DEFAUT);
    }

    public TenantDataSourceRegistry(
            DataSource centralDataSource,
            String centralUrl,
            String username,
            String password,
            String driverClassName,
            ReglagesPool reglages) {
        this.reglages = reglages == null ? ReglagesPool.PAR_DEFAUT : reglages;
        this.centralDataSource = centralDataSource;
        this.centralUrl = centralUrl;
        this.username = username;
        this.password = password;
        this.driverClassName = driverClassName;
        cache.put(CENTRAL_KEY, centralDataSource);
    }

    public DataSource getCentral() {
        return centralDataSource;
    }

    public DataSource resolve(String lookupKey) {
        if (lookupKey == null || lookupKey.isBlank() || CENTRAL_KEY.equals(lookupKey)) {
            return centralDataSource;
        }
        if (!lookupKey.matches("lims_[a-z0-9_]+")) {
            throw new UnauthorizedTenantException("Identifiant de tenant invalide : " + lookupKey);
        }
        if (!laboratoireExiste(lookupKey)) {
            throw new UnauthorizedTenantException("Tenant inconnu : " + lookupKey);
        }
        return cache.computeIfAbsent(lookupKey, this::creerDataSource);
    }

    public DataSource enregistrer(String nomSchema) {
        DataSource dataSource = creerDataSource(nomSchema);
        cache.put(nomSchema, dataSource);
        return dataSource;
    }

    /**
     * Ferme le pool du tenant puis le retire du cache. N'exige pas que la ligne
     * laboratoire soit déjà visible : la compensation peut s'exécuter avant le commit.
     */
    public void fermerEtRetirer(String nomSchema) {
        if (nomSchema == null || !nomSchema.matches("lims_[a-z0-9_]+")) {
            throw new IllegalArgumentException("Format de schéma invalide : " + nomSchema);
        }
        if (CENTRAL_KEY.equals(nomSchema) || "lims_central".equals(nomSchema)) {
            throw new IllegalArgumentException("Impossible de désenregistrer le schéma central");
        }
        DataSource removed = cache.remove(nomSchema);
        if (removed instanceof com.zaxxer.hikari.HikariDataSource hikari
                && removed != centralDataSource
                && !hikari.isClosed()) {
            hikari.close();
            log.info("Pool Hikari fermé pour le tenant : {}", nomSchema);
        }
    }

    /**
     * Retire un DataSource du cache après déprovisionnement d'un tenant.
     * Ne ferme pas le DataSource ici : préférer {@link #fermerEtRetirer(String)}.
     */
    public void desenregistrer(String nomSchema) {
        fermerEtRetirer(nomSchema);
    }

    public String urlPourSchema(String nomSchema) {
        return remplacerBase(centralUrl, nomSchema);
    }

    private boolean laboratoireExiste(String nomSchema) {
        Integer count = new JdbcTemplate(centralDataSource).queryForObject(
                "SELECT COUNT(*) FROM laboratoire WHERE nom_schema = ?",
                Integer.class,
                nomSchema);
        return count != null && count > 0;
    }

    private DataSource creerDataSource(String nomSchema) {
        log.info("Ouverture de la DataSource tenant {}", nomSchema);
        com.zaxxer.hikari.HikariDataSource pool = DataSourceBuilder.create()
                .type(com.zaxxer.hikari.HikariDataSource.class)
                .url(urlPourSchema(nomSchema))
                .username(username)
                .password(password)
                .driverClassName(driverClassName)
                .build();
        // Sans ces réglages, Hikari garde 10 connexions ouvertes par laboratoire.
        pool.setPoolName("lims-" + nomSchema);
        pool.setMaximumPoolSize(reglages.maximum());
        pool.setMinimumIdle(Math.min(reglages.minimumInactif(), reglages.maximum()));
        pool.setConnectionTimeout(reglages.delaiConnexionMs());
        pool.setIdleTimeout(reglages.delaiInactiviteMs());
        return pool;
    }

    /** Taille et délais du pool de connexions de chaque laboratoire. */
    public record ReglagesPool(int maximum, int minimumInactif, long delaiConnexionMs, long delaiInactiviteMs) {
        public static final ReglagesPool PAR_DEFAUT = new ReglagesPool(10, 0, 30_000, 120_000);
    }

    static String remplacerBase(String jdbcUrl, String nomSchema) {
        int schemeEnd = jdbcUrl.indexOf("://");
        int pathStart = jdbcUrl.indexOf('/', schemeEnd + 3);
        if (pathStart < 0) {
            throw new IllegalArgumentException("URL JDBC sans nom de base : " + jdbcUrl);
        }
        int queryStart = jdbcUrl.indexOf('?', pathStart);
        String prefix = jdbcUrl.substring(0, pathStart + 1);
        String suffix = queryStart >= 0 ? jdbcUrl.substring(queryStart) : "";
        return prefix + nomSchema + suffix;
    }
}
