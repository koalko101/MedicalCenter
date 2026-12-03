package com.medical.trustedapp.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DoctorCredentialInput(
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 180) String institution,
        @Min(1900) @Max(2100) int issueYear,
        @NotBlank @Pattern(regexp = "^https://.{1,500}$") String documentUrl) {
}
