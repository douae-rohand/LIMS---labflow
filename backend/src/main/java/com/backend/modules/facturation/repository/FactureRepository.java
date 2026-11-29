package com.backend.modules.facturation.repository;

import com.backend.modules.facturation.entity.Facture;
import com.backend.modules.facturation.dto.DemandeFacturableDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FactureRepository extends JpaRepository<Facture, Long> {

    Optional<Facture> findByNumero(String numero);

    /** Verrouille la facture jusqu'à la fin de la transaction (encaissement, annulation). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Facture f WHERE f.id = :id")
    Optional<Facture> verrouiller(@Param("id") Long id);

    Page<Facture> findByDemande_Client_Id(Long clientId, Pageable pageable);

    Page<Facture> findByDemande_Client_UtilisateurId(Long utilisateurId, Pageable pageable);

    List<Facture> findByDemande_Client_UtilisateurId(Long utilisateurId);

    Page<Facture> findByStatut(String statut, Pageable pageable);

    /**
     * Factures d'un client pour un laboratoire donné, avec la demande (et son
     * client) chargées en une requête : évite le N+1 sur {@code demande.numero}
     * et {@code client.ice}. Trié par date de facture décroissante.
     */
    @Query("""
            SELECT f FROM Facture f
            JOIN FETCH f.demande d
            LEFT JOIN FETCH d.client
            WHERE d.client.utilisateurId = :utilisateurId
            ORDER BY f.dateFacture DESC
            """)
    List<Facture> findParUtilisateurAvecDemande(@Param("utilisateurId") Long utilisateurId);

    /** Facture d'un client pour un laboratoire donné (détail espace client). */
    @Query("""
            SELECT f FROM Facture f
            JOIN FETCH f.demande d
            LEFT JOIN FETCH d.client
            WHERE f.id = :factureId AND d.client.utilisateurId = :utilisateurId
            """)
    Optional<Facture> findVisibleClientParId(@Param("factureId") Long factureId,
                                             @Param("utilisateurId") Long utilisateurId);

    boolean existsByDemandeId(Long demandeId);

    List<Facture> findByDemande_Id(Long demandeId);

    @Query("""
            SELECT f FROM Facture f
            JOIN FETCH f.demande d
            LEFT JOIN FETCH d.client c
            WHERE f.statut IN ('EN_RETARD', 'IMPAYEE', 'PARTIELLE', 'EMISE')
              AND f.dateEcheance < :aujourdHui
              AND f.montantHt > COALESCE((SELECT SUM(p.montant) FROM Paiement p WHERE p.facture = f), 0)
              AND (f.dateDerniereRelance IS NULL OR f.dateDerniereRelance < :limiteRelance)
            ORDER BY f.dateEcheance ASC
            """)
    List<Facture> listerEchuesPourRelance(@Param("aujourdHui") java.time.LocalDate aujourdHui,
                                         @Param("limiteRelance") java.time.LocalDate limiteRelance);

    @Query("SELECT COALESCE(SUM(p.montant), 0) FROM Paiement p WHERE p.facture.id = :factureId")
    java.math.BigDecimal montantPaye(@Param("factureId") Long factureId);

    /** Paiement net de la demande (les contre-passations, négatives, s'y retranchent). */
    @Query("SELECT COALESCE(SUM(p.montant), 0) FROM Paiement p WHERE p.facture.demande.id = :demandeId")
    java.math.BigDecimal montantPayeDemande(@Param("demandeId") Long demandeId);

    /** Plus grand numéro d'avoir de la série (préfixe {@code AV-AAAAMM-}). */
    @Query(value = "SELECT MAX(CAST(SUBSTRING(numero_avoir, :debut) AS UNSIGNED)) FROM facture WHERE numero_avoir LIKE :motif",
            nativeQuery = true)
    Integer dernierAvoir(@Param("motif") String motif, @Param("debut") int debut);

    @Modifying
    @Query(value = "UPDATE facture SET date_derniere_relance = CURDATE() WHERE id_facture = :factureId",
            nativeQuery = true)
    int marquerRelanceEnvoyee(@Param("factureId") Long factureId);

    @Query("""
            SELECT new com.backend.modules.facturation.dto.DemandeFacturableDto(
                d.id, d.numero, d.titre, c.raisonSociale, d.statut, d.dateSoumission,
                COALESCE(SUM(le.montant), 0))
            FROM Demande d
            LEFT JOIN d.client c
            LEFT JOIN LigneEssai le ON le.demande = d
            WHERE d.statut IN :statuts
              AND NOT EXISTS (
                  SELECT f.id FROM Facture f WHERE f.demande = d
              )
            GROUP BY d.id, d.numero, d.titre, c.raisonSociale, d.statut, d.dateSoumission
            ORDER BY d.dateSoumission DESC
            """)
    List<DemandeFacturableDto> listerDemandesFacturables(
            @Param("statuts") List<String> statuts, Pageable pageable);

    @Query("""
            SELECT f FROM Facture f
            JOIN f.demande d
            LEFT JOIN d.client c
            WHERE (:statut IS NULL OR f.statut = :statut)
              AND (:debut IS NULL OR f.dateFacture >= :debut)
              AND (:fin IS NULL OR f.dateFacture <= :fin)
              AND (:clientId IS NULL OR c.id = :clientId)
              AND (:q IS NULL OR :q = '' OR
                   LOWER(f.numero) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!' OR
                   LOWER(d.numero) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!' OR
                   LOWER(c.raisonSociale) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!')
            """)
    Page<Facture> rechercher(@Param("statut") String statut,
                             @Param("debut") java.time.LocalDate debut,
                             @Param("fin") java.time.LocalDate fin,
                             @Param("clientId") Long clientId,
                             @Param("q") String q,
                             Pageable pageable);

    @Query("SELECT SUM(f.montantHt) FROM Facture f WHERE f.dateFacture BETWEEN :debut AND :fin AND f.statut <> 'ANNULEE'")
    java.math.BigDecimal sumMontantHtBetween(@Param("debut") java.time.LocalDate debut,
                                            @Param("fin") java.time.LocalDate fin);

    @Query("SELECT SUM(p.montant) FROM Paiement p WHERE p.datePaiement BETWEEN :debut AND :fin")
    java.math.BigDecimal sumMontantBetween(@Param("debut") java.time.LocalDate debut,
                                          @Param("fin") java.time.LocalDate fin);

    @Query("SELECT SUM(f.montantHt - COALESCE((SELECT SUM(p.montant) FROM Paiement p WHERE p.facture.id = f.id), 0)) FROM Facture f WHERE f.dateFacture BETWEEN :debut AND :fin AND f.statut NOT IN ('PAYEE', 'ANNULEE')")
    java.math.BigDecimal sumImpayeBetween(@Param("debut") java.time.LocalDate debut,
                                         @Param("fin") java.time.LocalDate fin);

    @Query("SELECT COUNT(f) FROM Facture f WHERE f.dateFacture BETWEEN :debut AND :fin AND f.statut NOT IN ('PAYEE', 'ANNULEE')")
    Long countImpayeesBetween(@Param("debut") java.time.LocalDate debut,
                              @Param("fin") java.time.LocalDate fin);

    @Query("SELECT COUNT(f) FROM Facture f WHERE f.statut NOT IN ('PAYEE', 'ANNULEE') AND f.dateEcheance < :date")
    Long countEnRetardBefore(@Param("date") java.time.LocalDate date);

    @Query("SELECT MAX(CAST(SUBSTRING(f.numero, 12, 3) AS integer)) FROM Facture f WHERE YEAR(f.dateFacture) = :annee AND MONTH(f.dateFacture) = :mois")
    Integer maxNumeroDuMois(@Param("annee") int annee, @Param("mois") int mois);

    @Query("SELECT SUM(f.montantHt) FROM Facture f WHERE YEAR(f.dateFacture) = :annee AND MONTH(f.dateFacture) = :mois AND f.statut <> 'ANNULEE'")
    java.math.BigDecimal sumMontantHtByMonth(@Param("annee") int annee, @Param("mois") int mois);
}
