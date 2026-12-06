package com.backend.modules.auth.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Comptes de démonstration (migrations {@code seed_demo_*}) : leur mot de passe est public, il est
 * écrit dans le dépôt. Ils ne sont utilisables que si {@code app.comptes-demo.autorises} vaut
 * {@code true} (développement, soutenance) ; sinon ils sont traités comme désactivés : connexion
 * refusée, jetons et sessions temps réel déjà ouverts rejetés à la requête suivante.
 * <p>
 * Un compte de démo est reconnu à l'empreinte exacte de ce mot de passe public, commune à tous les
 * comptes semés. Un compte dont le mot de passe a été changé n'est plus concerné.
 */
@Slf4j
@Component
public class ComptesDemo {

    /** Empreinte BCrypt du mot de passe de démonstration, commune à tous les comptes semés. */
    static final String EMPREINTE_DEMO = "$2a$10$.kzwyrGQxJnjnsSsbpk8w.7JwybNZDiqb1fGZwcfWgZhNgJOITEN2";

    private final boolean autorises;

    public ComptesDemo(@Value("${app.comptes-demo.autorises:false}") boolean autorises) {
        this.autorises = autorises;
        if (autorises) {
            log.warn("Comptes de démonstration AUTORISÉS (mot de passe public) : à désactiver hors développement "
                    + "(APP_COMPTES_DEMO_AUTORISES=false).");
        } else {
            log.info("Comptes de démonstration bloqués.");
        }
    }

    /** Vrai si ce compte est un compte de démo et que les comptes de démo sont bloqués. */
    public boolean bloque(String empreinteMotDePasse) {
        return !autorises && EMPREINTE_DEMO.equals(empreinteMotDePasse);
    }
}
