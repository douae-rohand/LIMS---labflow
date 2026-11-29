package com.backend.modules.panier.repository;

import com.backend.modules.panier.entity.Panier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PanierRepository extends JpaRepository<Panier, Long> {

    Optional<Panier> findByUtilisateurIdAndLaboratoireId(Long utilisateurId, Long laboratoireId);

    List<Panier> findByUtilisateurId(Long utilisateurId);

    @Query("SELECT CASE WHEN COUNT(lp) > 0 THEN true ELSE false END FROM LignePanier lp WHERE lp.essaiId = :essaiId")
    boolean existsByEssaiId(@Param("essaiId") Long essaiId);

    /** Les identifiants d'essai sont propres à chaque laboratoire : le panier doit être du même laboratoire. */
    @Query("SELECT CASE WHEN COUNT(lp) > 0 THEN true ELSE false END FROM LignePanier lp WHERE lp.essaiId = :essaiId AND lp.panier.laboratoireId = :laboratoireId")
    boolean existsByEssaiIdEtLaboratoire(@Param("essaiId") Long essaiId, @Param("laboratoireId") Long laboratoireId);
}
