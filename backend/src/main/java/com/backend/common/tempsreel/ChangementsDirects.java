package com.backend.common.tempsreel;

import com.backend.common.tenant.TenantContext;
import com.backend.common.util.ApresCommit;
import lombok.extern.slf4j.Slf4j;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.core.support.RepositoryFactoryBeanSupport;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;

/**
 * Temps réel des <b>mises à jour directes</b> ({@code @Modifying} : {@code UPDATE … WHERE statut = …}).
 * <p>
 * Ces requêtes ne passent pas par les entités : l'écouteur Hibernate ({@link EcouteurChangements})
 * ne les voit pas, et les écrans ouverts n'étaient pas rafraîchis (démarrage d'un essai, passage
 * en validation, annulation…). Chaque repository suivi reçoit ici un intercepteur : après une mise à
 * jour qui a touché au moins une ligne, le domaine est signalé <b>après commit</b>, avec la demande,
 * l'analyse ou la facture concernée (premier argument {@code Long}) pour prévenir aussi le client
 * propriétaire. Aucun service métier n'a besoin d'appeler quoi que ce soit.
 * <p>
 * Les tâches planifiées qui écrivent en JDBC sans repository appellent {@link #signaler} elles-mêmes.
 */
@Slf4j
@Component
public class ChangementsDirects implements BeanPostProcessor {

    /** Référence transmise au diffuseur selon l'entité du repository (voir DiffuseurTempsReel). */
    private static final Map<String, String> REFERENCES = Map.of(
            "Demande", "DEMANDE", "LigneEssai", "LIGNE", "Facture", "FACTURE");

    private final ObjectProvider<DiffuseurTempsReel> diffuseur;

    public ChangementsDirects(ObjectProvider<DiffuseurTempsReel> diffuseur) {
        this.diffuseur = diffuseur;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof RepositoryFactoryBeanSupport<?, ?, ?> fabrique) {
            fabrique.addRepositoryFactoryCustomizer(factory -> factory.addRepositoryProxyPostProcessor((proxy, info) -> {
                String entite = info.getDomainType().getSimpleName();
                String domaine = EcouteurChangements.domaine(entite);
                if (domaine != null) {
                    proxy.addAdvice(intercepteur(domaine, REFERENCES.get(entite)));
                }
            }));
        }
        return bean;
    }

    private MethodInterceptor intercepteur(String domaine, String refType) {
        return invocation -> {
            Object resultat = invocation.proceed();
            if (invocation.getMethod().isAnnotationPresent(Modifying.class)
                    && resultat instanceof Number lignes && lignes.longValue() > 0) {
                Long refId = refType == null ? null : Arrays.stream(invocation.getArguments())
                        .filter(Long.class::isInstance).map(Long.class::cast).findFirst().orElse(null);
                signaler(domaine, TenantContext.getCurrentTenant(), refType, refId);
            }
            return resultat;
        };
    }

    /**
     * Signale, après commit (ou aussitôt hors transaction), un changement fait sans passer par une entité.
     *
     * @param schema schéma du laboratoire touché ({@code lims_…})
     */
    public void signaler(String domaine, String schema, String refType, Long refId) {
        DiffuseurTempsReel.Changement changement = new DiffuseurTempsReel.Changement(domaine, schema, null, refType, refId);
        log.debug("Mise à jour directe signalée : {} ({}, {} {})", domaine, schema, refType, refId);
        ApresCommit.executer(() -> diffuseur.ifAvailable(d -> d.signaler(changement)));
    }
}
