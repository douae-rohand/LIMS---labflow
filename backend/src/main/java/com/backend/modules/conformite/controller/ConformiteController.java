package com.backend.modules.conformite.controller;

import com.backend.common.dto.ApiResponse;
import com.backend.modules.conformite.dto.NonConformiteDto;
import com.backend.modules.conformite.entity.StatutNonConformite;
import com.backend.modules.conformite.service.ConformiteService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/conformite") @RequiredArgsConstructor
@Tag(name = "Conformité", description = "Gestion des non-conformités (M13)")
public class ConformiteController {

    private final ConformiteService conformiteService;

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_CONFORMITE_CONSULTER')")
    public ResponseEntity<ApiResponse<Page<NonConformiteDto>>> lister(
            @RequestParam(required = false) StatutNonConformite statut,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(conformiteService.lister(statut, PageRequest.of(page, size))));
    }
}
