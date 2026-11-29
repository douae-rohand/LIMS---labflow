package com.backend.modules.plateforme.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Les scripts du jeu de démonstration sont exécutés comme au démarrage (ResourceDatabasePopulator),
 * sur une connexion simulée : chaque instruction doit rester entière (aucun « ; » ni « -- » d'un
 * texte ne doit la couper).
 */
class DemoSeedScriptsTest {

    private static final Pattern DEBUT = Pattern.compile("^(SET|DELETE|TRUNCATE|INSERT|UPDATE)\\b.*", Pattern.DOTALL);

    @Test
    void chaqueScriptSeDecoupeEnInstructionsCompletes() throws Exception {
        for (String nom : List.of("central", "lims_atlas", "lims_nord")) {
            ClassPathResource ressource = new ClassPathResource("seed/demo/" + nom + ".sql");
            String script = ressource.getContentAsString(StandardCharsets.UTF_8);
            List<String> instructions = executer(ressource);
            assertTrue(instructions.size() > 20, nom + " : trop peu d'instructions");
            for (String instruction : instructions) {
                assertTrue(DEBUT.matcher(instruction.strip()).matches(),
                        nom + " : instruction coupée : " + instruction.substring(0, Math.min(120, instruction.length())));
            }
            long inserts = instructions.stream().filter(i -> i.strip().startsWith("INSERT")).count();
            assertEquals(script.lines().filter(l -> l.startsWith("INSERT")).count(), inserts,
                    nom + " : nombre d'INSERT différent après découpage");
        }
    }

    @Test
    void pdfSimpleEstUnPdf() {
        String pdf = new String(DemoDataSeeder.pdfSimple("ordonnance-alami.pdf (copie)"), StandardCharsets.US_ASCII);
        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.endsWith("%%EOF"));
    }

    private static List<String> executer(ClassPathResource ressource) throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connexion = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(dataSource.getConnection()).thenReturn(connexion);
        when(connexion.createStatement()).thenReturn(statement);
        when(statement.getUpdateCount()).thenReturn(-1); // plus aucun résultat : fin de l'instruction
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(ressource);
        populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        populator.execute(dataSource);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement, atLeastOnce()).execute(sql.capture());
        return sql.getAllValues();
    }
}
