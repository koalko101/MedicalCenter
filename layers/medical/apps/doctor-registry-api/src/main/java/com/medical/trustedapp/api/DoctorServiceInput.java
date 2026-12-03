package com.medical.trustedapp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DoctorServiceInput(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 700) String description,
        @NotBlank @Size(max = 80) String price) {
}
