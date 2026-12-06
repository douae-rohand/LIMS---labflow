package com.backend.modules.demande.repository;

import com.backend.modules.demande.entity.Demande;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DemandeRepository extends JpaRepository<Demande, Long> {

    Optional<Demande> findByNumero(String numero);

    Page<Demande> findByClient_Id(Long clientId, Pageable pageable);

    Page<Demande> findByClient_UtilisateurId(Long utilisateurId, Pageable pageable);

    java.util.List<Demande> findByClient_UtilisateurId(Long utilisateurId);

    Optional<Demande> findByIdAndClient_UtilisateurId(Long id, Long utilisateurId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Demande d WHERE d.id = :id")
    Optional<Demande> findByIdForUpdate(@Param("id") Long id);

    Page<Demande> findByStatut(String statut, Pageable pageable);

    long countByStatut(String statut);

    /** Demandes dans ces statuts, client chargé en une requête, les plus récentes d'abord. */
    @Query("""
            SELECT d FROM Demande d LEFT JOIN FETCH d.client
            WHERE d.statut IN :statuts
            ORDER BY d.dateSoumission DESC
            """)
    List<Demande> findAvecClientParStatuts(@Param("statuts") Collection<String> statuts);

    @Query("SELECT d.id FROM Demande d WHERE d.statut IN :statuts")
    List<Long> findIdsParStatuts(@Param("statuts") Collection<String> statuts);

    /**
     * Recherche les demandes du schéma courant.
     * {@code q} et {@code statut} vides signifient « sans filtre ».
     */
    @Query(
            value = """
                    SELECT d FROM Demande d
                    LEFT JOIN d.client c
                    LEFT JOIN d.patient p
                    WHERE (:filtrerStatut = false OR d.statut IN :statuts)
                      AND (
                            :q = ''
                            OR LOWER(d.numero) LIKE LOWER(CONCAT('%', :q, '%'))
                            OR LOWER(d.titre) LIKE LOWER(CONCAT('%', :q, '%'))
                            OR (c.raisonSociale IS NOT NULL AND LOWER(c.raisonSociale) LIKE LOWER(CONCAT('%', :q, '%')))
                            OR (p.nom IS NOT NULL AND LOWER(p.nom) LIKE LOWER(CONCAT('%', :q, '%')))
                            OR (p.prenom IS NOT NULL AND LOWER(p.prenom) LIKE LOWER(CONCAT('%', :q, '%')))
                      )
                    """,
            countQuery = """
                    SELECT COUNT(d) FROM Demande d
                    LEFT JOIN d.client c
                    LEFT JOIN d.patient p
                    WHERE (:filtrerStatut = false OR d.statut IN :statuts)
                      AND (
                            :q = ''
                            OR LOWER(d.numero) LIKE LOWER(CONCAT('%', :q, '%'))
                            OR LOWER(d.titre) LIKE LOWER(CONCAT('%', :q, '%'))
                            OR (c.raisonSociale IS NOT NULL AND LOWER(c.raisonSociale) LIKE LOWER(CONCAT('%', :q, '%')))
                            OR (p.nom IS NOT NULL AND LOWER(p.nom) LIKE LOWER(CONCAT('%', :q, '%')))
                            OR (p.prenom IS NOT NULL AND LOWER(p.prenom) LIKE LOWER(CONCAT('%', :q, '%')))
                      )
                    """)
    Page<Demande> rechercher(
            @Param("q") String q,
            @Param("filtrerStatut") boolean filtrerStatut,
            @Param("statuts") Collection<String> statuts,
            Pageable pageable);

    /**
     * Retourne le numéro de séquence maximal pour un préfixe de numéro donné
     * (ex. {@code 202610-}). Le parsing se fait en SQL (SUBSTRING + CAST),
     * jamais en Java. Retourne 0 si aucune demande ne porte ce préfixe.
     */
    @Query(value = """
            SELECT COALESCE(MAX(CAST(SUBSTRING(numero, 8) AS UNSIGNED)), 0)
            FROM demande WHERE numero LIKE :prefix
            """, nativeQuery = true)
    long findMaxSequenceForPrefix(@Param("prefix") String prefix);

    /** Annule atomiquement une demande si son statut fait partie de {@code statuts} (sinon 0). */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE Demande d
            SET d.statut = 'ANNULEE', d.motif = :motif
            WHERE d.id = :id AND d.statut IN :statuts
            """)
    int annulerSiStatut(@Param("id") Long id,
                        @Param("motif") String motif,
                        @Param("statuts") Collection<String> statuts);

    @Query("SELECT COUNT(d) FROM Demande d WHERE d.dateSoumission BETWEEN :debut AND :fin")
    Long countByDateSoumissionBetween(@Param("debut") java.time.Instant debut,
                                      @Param("fin") java.time.Instant fin);

    @Query("SELECT d.statut, COUNT(d) FROM Demande d GROUP BY d.statut")
    List<Object[]> countByStatut();

    @Query("SELECT YEAR(d.dateSoumission), MONTH(d.dateSoumission), COUNT(d) FROM Demande d GROUP BY YEAR(d.dateSoumission), MONTH(d.dateSoumission) ORDER BY YEAR(d.dateSoumission), MONTH(d.dateSoumission)")
    List<Object[]> countByMonth();

    @Query("SELECT d.id, d.numero, d.titre, d.statut, d.dateSoumission, c.raisonSociale FROM Demande d LEFT JOIN d.client c ORDER BY d.dateSoumission DESC")
    org.springframework.data.domain.Page<Object[]> listerPourExport(org.springframework.data.domain.Pageable pageable);

    // ---------------------------------------------------------------
    // CMD-13 : transitions atomiques pour l'espace technicien
    // ---------------------------------------------------------------

    /**
     * Passe la demande en EN_COURS au premier essai démarré, si aucune analyse n'avait encore démarré
     * (ACCEPTEE, ECHANTILLONS_RECUS ou PLANIFIEE).
     * Retourne 1 si la transition a eu lieu, 0 si la demande avait déjà un autre statut.
     * Protège ANNULEE/REFUSEE : la condition WHERE filtre sur les statuts d'avant démarrage.
     */
    @Query("SELECT d.statut FROM Demande d WHERE d.id = :id")
    String statutDe(@Param("id") Long id);

    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE Demande d
            SET d.statut = 'EN_COURS'
            WHERE d.id = :id AND d.statut IN ('ACCEPTEE', 'ECHANTILLONS_RECUS', 'PLANIFIEE')
            """)
    int passerEnCoursSiAcceptee(@Param("id") Long id);

    /**
     * Passe la demande EN_COURS → EN_VALIDATION, uniquement si elle est encore EN_COURS.
     * Appelé après avoir vérifié que toutes les lignes sont TERMINE ou NON_REALISABLE.
     * Retourne 1 si la transition a eu lieu, 0 sinon.
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE Demande d
            SET d.statut = 'EN_VALIDATION'
            WHERE d.id = :id AND d.statut = 'EN_COURS'
            """)
    int passerEnValidationSiEnCours(@Param("id") Long id);

    /** Passe en validation une demande en traitement, démarrée ou non (toutes ses analyses sont closes). */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE Demande d
            SET d.statut = 'EN_VALIDATION'
            WHERE d.id = :id AND d.statut IN ('ACCEPTEE', 'ECHANTILLONS_RECUS', 'PLANIFIEE', 'EN_COURS')
            """)
    int passerEnValidationSiEnTraitement(@Param("id") Long id);

    /** Clôture une demande en traitement dont aucune analyse n'a pu être réalisée. */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE Demande d
            SET d.statut = 'ANNULEE'
            WHERE d.id = :id
              AND d.statut IN ('ACCEPTEE', 'ECHANTILLONS_RECUS', 'PLANIFIEE', 'EN_COURS', 'EN_VALIDATION')
            """)
    int annulerSiEnTraitement(@Param("id") Long id);
}
