package com.backend.modules.rapport.controller;

import com.backend.common.dto.ApiResponse;
import com.backend.modules.rapport.dto.RapportDto;
import com.backend.modules.rapport.dto.RapportTravailDto;
import com.backend.modules.rapport.service.RapportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/rapports")
@RequiredArgsConstructor
@Tag(name = "Rapports", description = "Signature des rapports d'analyse (M07)")
public class RapportController {

    private final RapportService rapportService;

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_RAPPORTS_GERER')")
    public ResponseEntity<ApiResponse<RapportDto>> trouverParId(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(rapportService.trouverParId(id)));
    }

    @GetMapping("/demande/{demandeId}")
    @PreAuthorize("hasAuthority('PERM_RAPPORTS_GERER')")
    public ResponseEntity<ApiResponse<Page<RapportDto>>> listerParDemande(
            @PathVariable Long demandeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(rapportService.listerParDemande(demandeId, PageRequest.of(page, size))));
    }

    @GetMapping("/travail")
    @PreAuthorize("hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Demandes terminées avec leur rapport (à signer ou signé)")
    public ResponseEntity<ApiResponse<List<RapportTravailDto>>> travail() {
        return ResponseEntity.ok(ApiResponse.success(rapportService.travail()));
    }

    @GetMapping("/demande/{demandeId}/apercu")
    @PreAuthorize("hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Aperçu PDF du rapport avant signature")
    public ResponseEntity<byte[]> apercu(@PathVariable Long demandeId) {
        return pdf("apercu-rapport.pdf", rapportService.apercuDemande(demandeId), false);
    }

    @PostMapping("/demande/{demandeId}/signer")
    @PreAuthorize("hasRole('RESPONSABLE') and hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Signer le rapport de la demande (visible du client)")
    public ResponseEntity<ApiResponse<RapportTravailDto>> signer(@PathVariable Long demandeId,
                                                               @RequestBody(required = false) SignerRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Rapport signé",
                rapportService.signerDemande(demandeId, request == null ? null : request.motDePasse())));
    }

    @PostMapping("/{id}/renvoyer")
    @PreAuthorize("hasRole('RESPONSABLE') and hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Renvoyer au client l'e-mail de mise à disposition d'un rapport signé")
    public ResponseEntity<ApiResponse<Void>> renvoyer(@PathVariable Long id) {
        rapportService.renvoyerAuClient(id);
        return ResponseEntity.ok(ApiResponse.success("Rapport renvoyé au client", null));
    }

    @PostMapping("/{id}/envoyer")
    @PreAuthorize("hasRole('RESPONSABLE') and hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Envoyer un rapport signé au client (statut SIGNE → ENVOYE)")
    public ResponseEntity<ApiResponse<RapportTravailDto>> envoyer(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Rapport envoyé au client",
                rapportService.envoyerRapport(id)));
    }

    @GetMapping("/{id}/analyses")
    @PreAuthorize("hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Analyses figurant dans le rapport (choix des analyses à corriger)")
    public ResponseEntity<ApiResponse<List<RapportService.AnalyseRapport>>> analyses(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(rapportService.analysesDuRapport(id)));
    }

    @PostMapping("/{id}/reviser")
    @PreAuthorize("hasRole('RESPONSABLE') and hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Ouvrir une version corrigée : le rapport est archivé, les analyses choisies repartent en correction")
    public ResponseEntity<ApiResponse<Void>> reviser(@PathVariable Long id,
                                                     @jakarta.validation.Valid @RequestBody RevisionRequest request) {
        rapportService.reviser(id, request.motif(), request.lignes());
        return ResponseEntity.ok(ApiResponse.success("Révision ouverte : la version corrigée sera émise à la prochaine signature", null));
    }

    /** Motif de la correction et analyses à refaire (liste vide : correction sans nouveau résultat). */
    public record RevisionRequest(
            @jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Size(min = 5, max = 500) String motif,
            List<Long> lignes) {
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAuthority('PERM_RAPPORTS_GERER')")
    @Operation(summary = "Télécharger le PDF signé")
    public ResponseEntity<byte[]> telecharger(@PathVariable Long id) {
        RapportService.FichierRapport fichier = rapportService.telecharger(id);
        return pdf(fichier.nom(), fichier.contenu(), true);
    }

    /** Confirmation de l'identité du signataire. */
    public record SignerRequest(String motDePasse) {
    }

    private static ResponseEntity<byte[]> pdf(String nom, byte[] contenu, boolean telechargement) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (telechargement ? "attachment" : "inline") + "; filename=\"" + nom.replace("\"", "") + "\"")
                .body(contenu);
    }
}
