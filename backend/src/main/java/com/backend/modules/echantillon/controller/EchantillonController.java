package com.backend.modules.echantillon.controller;

import com.backend.common.dto.ApiResponse;
import com.backend.modules.echantillon.dto.EchantillonDto;
import com.backend.modules.echantillon.service.EchantillonService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/echantillons")
@RequiredArgsConstructor
@Tag(name = "Echantillons", description = "Gestion des échantillons (M03)")
public class EchantillonController {

    private final EchantillonService echantillonService;

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_DEMANDES_SUIVI')")
    public ResponseEntity<ApiResponse<EchantillonDto>> trouverParId(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(echantillonService.trouverParId(id)));
    }

    @GetMapping("/demande/{demandeId}")
    @PreAuthorize("hasAuthority('PERM_DEMANDES_SUIVI')")
    public ResponseEntity<ApiResponse<Page<EchantillonDto>>> listerParDemande(
            @PathVariable Long demandeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                echantillonService.listerParDemande(demandeId, PageRequest.of(page, size))));
    }
}
