package com.backend.modules.planification.service;

import com.backend.common.audit.JournalAuditService;
import com.backend.common.exception.BusinessRuleException;
import com.backend.common.exception.ResourceNotFoundException;
import com.backend.common.security.SecurityUtils;
import com.backend.modules.auth.security.UtilisateurPrincipal;
import com.backend.modules.demande.entity.Demande;
import com.backend.modules.demande.entity.StatutDemande;
import com.backend.modules.demande.repository.DemandeRepository;
import com.backend.modules.demande.service.AvancementDemandeService;
import com.backend.modules.essai.entity.LigneEssai;
import com.backend.modules.essai.entity.StatutEssai;
import com.backend.modules.essai.repository.LigneEssaiRepository;
import com.backend.modules.technicien.service.TechnicienService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Le responsable clôt une analyse non démarrée que le laboratoire ne pourra pas réaliser :
 * échantillon non conforme jamais remplacé, ou échantillon jamais reçu.
 *
 * <p>Sans cette action, une telle analyse ne peut être ni affectée (échantillon conforme exigé)
 * ni déclarée non réalisable (réservé au technicien affecté) : la demande attend sans fin.
 */
@Service
@RequiredArgsConstructor
public class AnalyseNonRealisableService {

    private final LigneEssaiRepository ligneEssaiRepository;
    private final DemandeRepository demandeRepository;
    private final AvancementDemandeService avancementDemande;
    private final TechnicienService technicienService;
    private final JournalAuditService journalAuditService;

    @Transactional
    public void declarer(Long ligneId, String motif) {
        UtilisateurPrincipal acteur = SecurityUtils.principalCourant();
        LigneEssai ligne = ligneEssaiRepository.findById(ligneId)
                .orElseThrow(() -> new ResourceNotFoundException("LigneEssai", "id", ligneId));
        Long demandeId = ligne.getDemande().getId();
        // Verrou sur la demande : pas de réception ni de démarrage simultané sur la même demande.
        Demande demande = demandeRepository.findByIdForUpdate(demandeId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande", "id", demandeId));
        if (!StatutDemande.EN_TRAITEMENT.contains(StatutDemande.depuis(demande.getStatut()))) {
            throw new BusinessRuleException("DEMANDE_NON_PLANIFIABLE",
                    "La demande " + demande.getNumero() + " n'est plus en traitement.");
        }
        StatutEssai statut = ligne.getStatut();
        if (statut != null && statut != StatutEssai.ATTENTE_ECHANTILLON) {
            throw new BusinessRuleException("ESSAI_STATUT_INVALIDE",
                    "Seule une analyse non démarrée peut être déclarée non réalisable ici "
                            + "(le technicien affecté le fait pour une analyse en cours).");
        }
        if (ligne.getEchantillon() != null && Boolean.TRUE.equals(ligne.getEchantillon().getConformite())) {
            throw new BusinessRuleException("ECHANTILLON_CONFORME",
                    "L'analyse a un échantillon conforme : affectez-la à un technicien.");
        }
        String motifPropre = motif.trim();
        String statutAvant = statut == null ? "A_RECEVOIR" : statut.name();
        ligne.setStatut(StatutEssai.NON_REALISABLE);
        ligne.setMotif(motifPropre);
        ligne.setDateFin(Instant.now());
        ligneEssaiRepository.save(ligne);
        journalAuditService.enregistrer("ESSAI_NON_REALISABLE", "LigneEssai", ligneId, acteur.getEmail(),
                statutAvant, "NON_REALISABLE", motifPropre, acteur.getLaboratoireId());

        // Toutes non réalisables : demande close. En cours : passage en validation si tout est clos.
        technicienService.tenterTransitionEnValidation(demandeId, acteur.getEmail(), acteur.getLaboratoireId());
        demandeRepository.findById(demandeId).ifPresent(d -> {
            if (StatutDemande.avantDemarrage(d.getStatut())) {
                // Les analyses restantes peuvent rendre la demande « échantillons reçus » ou « planifiée ».
                avancementDemande.recalculer(d, acteur.getEmail(), acteur.getLaboratoireId());
            }
        });
    }
}
