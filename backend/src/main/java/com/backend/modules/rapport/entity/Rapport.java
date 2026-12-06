package com.backend.modules.rapport.entity;

import com.backend.modules.demande.entity.Demande;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "rapport", uniqueConstraints = {
        @UniqueConstraint(name = "uk_rapport_numero_version", columnNames = {"numero", "version"})
})
public class Rapport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_rapport")
    private Long id;

    @Column(nullable = false, length = 50)
    private String numero;

    @Builder.Default
    private Short version = 1;

    @Column(name = "date_emission")
    private Instant dateEmission;

    @Column(length = 50)
    private String statut;

    @Column(name = "date_signature")
    private Instant dateSignature;

    @Column(name = "cle_pdf", length = 500)
    private String clePdf;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "demande_id", nullable = false)
    private Demande demande;

    @Column(name = "signataire_id")
    private Long signataireId;

    /** Envoi au client (le rapport devient visible dans son espace). */
    @Column(name = "date_envoi")
    private Instant dateEnvoi;

    /** Remise au patient au guichet (patient sans compte). */
    @Column(name = "date_remise")
    private Instant dateRemise;

    @Column(name = "remis_par")
    private Long remisPar;

    /** Personne qui a reçu le rapport (le patient ou son représentant). */
    @Column(name = "remis_a", length = 150)
    private String remisA;

    /** Version que celle-ci remplace (version corrigée). */
    @Column(name = "remplace_id")
    private Long remplaceId;

    /** Motif de la révision, porté par la version remplacée (ARCHIVE). */
    @Column(name = "motif_revision", length = 500)
    private String motifRevision;
}
