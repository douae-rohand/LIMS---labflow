package com.backend.modules.plateforme.controller;

import com.backend.common.dto.ApiResponse;
import com.backend.modules.plateforme.dto.FichierGenere;
import com.backend.modules.plateforme.service.FactureCommissionService;
import com.backend.modules.plateforme.service.FactureCommissionService.RecapitulatifCommissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;

/** Commissions à facturer à tous les laboratoires pour un mois donné. */
@RestController
@RequestMapping("/api/plateforme/commissions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMINISTRATEUR')")
@Tag(name = "Plateforme — Commissions", description = "Commissions dues par les laboratoires, mois par mois")
public class CommissionsPlateformeController {

    private final FactureCommissionService factureCommissionService;

    @GetMapping
    @Operation(summary = "Commission due par chaque laboratoire pour le mois (défaut : mois précédent)")
    public ResponseEntity<ApiResponse<RecapitulatifCommissions>> recapitulatif(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth mois) {
        return ResponseEntity.ok(ApiResponse.success(factureCommissionService.recapitulatif(mois)));
    }

    @GetMapping("/export")
    @Operation(summary = "Exporter les commissions du mois en PDF, Excel ou CSV")
    public ResponseEntity<byte[]> exporter(
            @RequestParam String format,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth mois) {
        FichierGenere fichier = factureCommissionService.exporterRecapitulatif(mois, format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fichier.nom() + "\"")
                .contentType(MediaType.parseMediaType(fichier.typeMime()))
                .body(fichier.contenu());
    }
}
