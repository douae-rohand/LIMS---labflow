package com.backend.modules.plateforme.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaboratoirePublicDto {
    private Long id;
    private String code;
    private String raisonSociale;
    private String ville;
    private String adresse;
    private String telephone;
    private String email;
    private String ice;
    private String statut;
    private Double latitude;
    private Double longitude;
    /** Horaires d'ouverture (lundi → dimanche), voir {@code Laboratoire#horaires}. */
    private String horaires;
    /** Domaines d'analyse proposés (catalogue actif). */
    private java.util.List<String> domaines;
    private Integer nombreAnalyses;
    /** Fourchette de tarifs indicatifs du catalogue (MAD). */
    private java.math.BigDecimal tarifMin;
    private java.math.BigDecimal tarifMax;
}
