package com.backend.modules.plateforme.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HistoriqueDecisionDto {
    private String evenement;
    private Instant date;
    private String detail;
    /** Auteur de l'action (nom complet), absent pour une action du demandeur ou du système. */
    private String auteur;
}
