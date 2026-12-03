package com.medical.trustedapp.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateDoctorRequest(
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @Size(max = 100) String middleName,
        @NotBlank @Pattern(regexp = "^\\+[1-9]\\d{1,14}$") String phone,
        @NotBlank @Size(max = 160) String specialization,
        @NotBlank @Size(max = 64) String licenseNumber,
        @NotBlank @Size(min = 14, max = 128) String temporaryPassword) {
}
