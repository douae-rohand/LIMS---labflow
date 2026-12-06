package com.backend.modules.rapport.entity;

import com.backend.modules.essai.entity.LigneEssai;
import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "rapport_ligne")
@IdClass(RapportLigneId.class)
public class RapportLigne {

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rapport_id", nullable = false)
    private Rapport rapport;

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ligne_essai_id", nullable = false)
    private LigneEssai ligneEssai;

    // Contenu imprimé, figé à la signature (null pour les rapports signés avant V43).
    @Column(length = 255)
    private String essai;

    @Column(length = 255)
    private String methode;

    @Column(length = 255)
    private String resultat;

    @Column(length = 50)
    private String unite;

    @Column(length = 100)
    private String reference;

    @Column(length = 30)
    private String conformite;

    @Column(name = "valide_par", length = 150)
    private String validePar;
}
