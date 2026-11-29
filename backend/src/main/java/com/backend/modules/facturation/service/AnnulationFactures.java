package com.backend.modules.facturation.service;

import com.backend.common.util.Numeroteur;
import com.backend.modules.facturation.entity.Facture;
import com.backend.modules.facturation.entity.StatutFacture;
import com.backend.modules.facturation.repository.FactureRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Règle commune d'annulation d'une demande : <b>seule une demande impayée s'annule</b>.
 * Dès qu'un paiement net existe (total ou partiel), l'annulation est refusée : le logiciel ne gère
 * pas les remboursements. Les factures d'une demande annulée sont annulées par un avoir numéroté
 * {@code AV-AAAAMM-NNN} (une facture ne se supprime jamais).
 * <p>À appeler dans la transaction du laboratoire (schéma tenant courant).
 */
@Component
@RequiredArgsConstructor
public class AnnulationFactures {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Casablanca");

    private final FactureRepository factureRepository;
    private final Numeroteur numeroteur;

    /**
     * Vrai si la demande a reçu un paiement net positif. Les factures sont verrouillées jusqu'à
     * la fin de la transaction : un encaissement simultané attend la décision.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean demandePayee(Long demandeId) {
        factureRepository.findByDemande_Id(demandeId).forEach(f -> factureRepository.verrouiller(f.getId()));
        BigDecimal paye = factureRepository.montantPayeDemande(demandeId);
        return paye != null && paye.signum() > 0;
    }

    /** Annule par un avoir les factures non encore annulées de la demande ; renvoie les numéros d'avoir. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> annulerParAvoir(Long demandeId, String motif) {
        List<String> avoirs = new ArrayList<>();
        for (Facture facture : factureRepository.findByDemande_Id(demandeId)) {
            if (StatutFacture.ANNULEE.name().equals(facture.getStatut())) {
                continue;
            }
            String prefixe = "AV-" + LocalDate.now(FUSEAU).format(DateTimeFormatter.ofPattern("yyyyMM")) + "-";
            int numero = numeroteur.prochain(prefixe.substring(0, prefixe.length() - 1), () -> {
                Integer dernier = factureRepository.dernierAvoir(prefixe + "%", prefixe.length() + 1);
                return dernier == null ? 0 : dernier;
            });
            String numeroAvoir = prefixe + String.format(Locale.ROOT, "%03d", numero);
            facture.setStatut(StatutFacture.ANNULEE.name());
            facture.setNumeroAvoir(numeroAvoir);
            facture.setDateAnnulation(Instant.now());
            facture.setMotifAnnulation(motif.length() > 500 ? motif.substring(0, 500) : motif);
            factureRepository.save(facture);
            avoirs.add(numeroAvoir);
        }
        return avoirs;
    }
}
