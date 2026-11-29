package com.backend.common.audit;

import com.backend.modules.plateforme.entity.Laboratoire;
import com.backend.modules.plateforme.repository.LaboratoireRepository;
import com.backend.modules.utilisateur.entity.Utilisateur;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Écriture du journal dans une transaction neuve, sur le thread asynchrone.
 * L'acteur est déjà résolu par e-mail : le SecurityContext n'est pas propagé.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JournalAuditEcriture {

    private final JournalAuditRepository journalAuditRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final LaboratoireRepository laboratoireRepository;

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persister(String action, String objet, String valeurAvant, String valeurApres,
                          String motif, String acteurEmail, Instant dateAction, Long laboratoireId) {
        try {
            // Action automatique (tâche planifiée, n8n) ou acteur supprimé : l'entrée est conservée,
            // attribuée au « Système ». Une trace d'audit ne se perd jamais faute d'auteur.
            Utilisateur auteur = acteurEmail == null || acteurEmail.isBlank() ? null
                    : utilisateurRepository.findByEmail(acteurEmail).orElse(null);
            if (auteur == null && acteurEmail != null && !acteurEmail.isBlank()) {
                log.warn("Audit [{}] : acteur {} introuvable, enregistré comme action système", action, acteurEmail);
                motif = motif == null || motif.isBlank() ? "Acteur : " + acteurEmail : motif + " (acteur : " + acteurEmail + ")";
            }
            Laboratoire laboratoire = null;
            if (laboratoireId != null) {
                laboratoire = laboratoireRepository.findById(laboratoireId).orElse(null);
                if (laboratoire == null) {
                    log.warn("Audit [{}] enregistré sans laboratoire : id {} introuvable", action, laboratoireId);
                }
            }
            // Sans laboratoire explicite : schéma de l'objet, sinon laboratoire de l'acteur.
            // Sans cela, l'administrateur ne voit pas l'action dans son journal.
            if (laboratoire == null && objet != null && objet.startsWith("lims_") && objet.indexOf('/') > 0) {
                laboratoire = laboratoireRepository.findByNomSchema(objet.substring(0, objet.indexOf('/')))
                        .orElse(null);
            }
            if (laboratoire == null && auteur != null) {
                laboratoire = auteur.getLaboratoire();
            }
            JournalAudit entree = JournalAudit.builder()
                    .code("AUD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                    .dateAction(dateAction == null ? Instant.now() : dateAction)
                    .action(action)
                    .objet(objet)
                    .valeurAvant(valeurAvant)
                    .valeurApres(valeurApres)
                    .motif(motif)
                    .utilisateur(auteur)
                    .laboratoire(laboratoire)
                    .build();
            journalAuditRepository.save(entree);
        } catch (Exception ex) {
            log.error("Erreur lors de la persistance de l'audit [action={}] : {}", action, ex.getMessage());
        }
    }
}
