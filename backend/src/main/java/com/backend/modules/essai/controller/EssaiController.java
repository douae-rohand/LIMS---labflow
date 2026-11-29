package com.backend.modules.essai.controller;

import com.backend.common.dto.ApiResponse;
import com.backend.modules.essai.dto.EssaiDto;
import com.backend.modules.essai.service.EssaiService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/essais") @RequiredArgsConstructor
@Tag(name = "Essais", description = "Réalisation des essais (M05)")
public class EssaiController {

    private final EssaiService essaiService;

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_DEMANDES_SUIVI')")
    public ResponseEntity<ApiResponse<EssaiDto>> trouverParId(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(essaiService.trouverParId(id)));
    }

    @GetMapping("/echantillon/{echantillonId}")
    @PreAuthorize("hasAuthority('PERM_DEMANDES_SUIVI')")
    public ResponseEntity<ApiResponse<List<EssaiDto>>> listerParEchantillon(@PathVariable Long echantillonId) {
        return ResponseEntity.ok(ApiResponse.success(essaiService.listerParEchantillon(echantillonId)));
    }
}
