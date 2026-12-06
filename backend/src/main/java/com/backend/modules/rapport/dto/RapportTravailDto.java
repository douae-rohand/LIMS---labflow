package com.backend.modules.rapport.dto;

import com.backend.modules.rapport.entity.StatutRapport;

import java.time.Instant;

/**
 * Demande terminée et son rapport : à signer (aucun rapport, projet, ou version remplacée ARCHIVE
 * en attente de sa version corrigée) ou signé.
 */
public record RapportTravailDto(
        Long demandeId,
        String demandeReference,
        String demandeTitre,
        String client,
        long nombreAnalyses,
        Long rapportId,
        String numero,
        StatutRapport statut,
        Instant dateEmission,
        Instant dateSignature,
        String signataire,
        Integer version,
        Instant dateEnvoi) {

    public RapportTravailDto(Long demandeId, String demandeReference, String demandeTitre, String client,
                             long nombreAnalyses, Long rapportId, String numero, StatutRapport statut,
                             Instant dateEmission, Instant dateSignature, String signataire) {
        this(demandeId, demandeReference, demandeTitre, client, nombreAnalyses, rapportId, numero, statut,
                dateEmission, dateSignature, signataire, null, null);
    }
}
