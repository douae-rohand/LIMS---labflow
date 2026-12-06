package com.backend.modules.planification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Motif obligatoire pour clore une analyse que le laboratoire ne peut pas réaliser. */
public record NonRealisableResponsableRequest(
        @NotBlank(message = "Indiquez le motif")
        @Size(min = 5, max = 500, message = "Le motif doit faire entre 5 et 500 caractères") String motif) {
}
