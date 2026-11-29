package com.backend.common.util;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.IntSupplier;

/**
 * Réserve des numéros de séquence sans doublon, dans la base du laboratoire courant.
 *
 * <p>Le compteur de la série ({@code compteur_numero}) est verrouillé jusqu'à la fin de la
 * transaction appelante : deux encaissements ou deux factures simultanés obtiennent des numéros
 * différents. Le plus grand numéro déjà présent est repris s'il dépasse le compteur, ce qui
 * couvre les lignes créées avant ce mécanisme.
 */
@Component
public class Numeroteur {

    @PersistenceContext
    private EntityManager entityManager;

    /** Prochain numéro de la série {@code cle}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int prochain(String cle, IntSupplier dernierExistant) {
        return reserver(cle, 1, dernierExistant);
    }

    /**
     * Réserve {@code quantite} numéros consécutifs et renvoie le premier.
     * Les numéros réservés sont {@code premier .. premier + quantite - 1}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int reserver(String cle, int quantite, IntSupplier dernierExistant) {
        if (quantite < 1) {
            throw new IllegalArgumentException("Quantité de numéros invalide : " + quantite);
        }
        entityManager.createNativeQuery("INSERT IGNORE INTO compteur_numero (cle, dernier) VALUES (?1, 0)")
                .setParameter(1, cle)
                .executeUpdate();
        Number courant = (Number) entityManager
                .createNativeQuery("SELECT dernier FROM compteur_numero WHERE cle = ?1 FOR UPDATE")
                .setParameter(1, cle)
                .getSingleResult();
        // Le compteur (lecture verrouillante) fait foi ; le maximum existant ne sert qu'au
        // démarrage d'une série déjà commencée avant ce mécanisme.
        int dernier = Math.max(courant.intValue(), Math.max(dernierExistant.getAsInt(), 0));
        int premier = dernier + 1;
        entityManager.createNativeQuery("UPDATE compteur_numero SET dernier = ?1 WHERE cle = ?2")
                .setParameter(1, dernier + quantite)
                .setParameter(2, cle)
                .executeUpdate();
        return premier;
    }
}
