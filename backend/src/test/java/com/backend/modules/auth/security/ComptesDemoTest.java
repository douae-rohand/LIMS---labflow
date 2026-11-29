package com.backend.modules.auth.security;

import com.backend.modules.utilisateur.entity.Role;
import com.backend.modules.utilisateur.entity.Utilisateur;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import com.backend.modules.utilisateur.service.UtilisateurDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ComptesDemoTest {

    private static final String AUTRE_EMPREINTE = new BCryptPasswordEncoder(4).encode("Un-autre-mot-de-passe-1");

    @Test
    void bloqueUniquementLeMotDePasseDeDemoQuandIlsNeSontPasAutorises() {
        ComptesDemo bloques = new ComptesDemo(false);
        assertTrue(bloques.bloque(ComptesDemo.EMPREINTE_DEMO));
        assertFalse(bloques.bloque(AUTRE_EMPREINTE), "un compte réel n'est jamais concerné");
        assertFalse(bloques.bloque(null));

        assertFalse(new ComptesDemo(true).bloque(ComptesDemo.EMPREINTE_DEMO), "autorisés en développement");
    }

    @Test
    void unCompteDeDemoBloqueEstChargeCommeDesactive() {
        assertFalse(charger(ComptesDemo.EMPREINTE_DEMO, false).isEnabled());
        assertTrue(charger(ComptesDemo.EMPREINTE_DEMO, true).isEnabled());
        assertTrue(charger(AUTRE_EMPREINTE, false).isEnabled());
    }

    private static UtilisateurPrincipal charger(String empreinte, boolean demoAutorises) {
        UtilisateurRepository repository = mock(UtilisateurRepository.class);
        AutorisationService autorisations = mock(AutorisationService.class);
        Role role = Role.builder().code("RESPONSABLE").build();
        Utilisateur utilisateur = Utilisateur.builder().id(1002L).email("resp.atlas@labflow.ma")
                .nom("Amrani").prenom("Sofia").motDePasseHash(empreinte).actif(true).role(role).build();
        when(repository.findByEmailWithRoleAndLaboratoire("resp.atlas@labflow.ma")).thenReturn(Optional.of(utilisateur));
        when(autorisations.effectives(anyLong(), any())).thenReturn(Set.of());
        return (UtilisateurPrincipal) new UtilisateurDetailsService(repository, autorisations, new ComptesDemo(demoAutorises))
                .loadUserByUsername("resp.atlas@labflow.ma");
    }
}
