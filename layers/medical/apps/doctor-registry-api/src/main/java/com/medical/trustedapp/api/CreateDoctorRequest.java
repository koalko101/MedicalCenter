package com.medical.trustedapp.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record CreateDoctorRequest(
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @Size(max = 100) String middleName,
        @NotBlank @Pattern(regexp = "^\\+[1-9]\\d{1,14}$") String phone,
        @NotBlank @Size(max = 160) String specialization,
        @NotBlank @Size(max = 64) String licenseNumber,
        @NotBlank @Size(min = 40, max = 4000) String biography,
        @NotBlank @Pattern(regexp = "^https://.{1,500}$") String photoUrl,
        @NotBlank @Email @Size(max = 255) String publicEmail,
        @NotBlank @Pattern(regexp = "^\\+[1-9]\\d{1,14}$") String publicPhone,
        @NotBlank @Size(max = 300) String officeAddress,
        @Min(0) int experienceYears,
        @NotEmpty @Size(max = 30) List<@Valid DoctorServiceInput> services,
        @NotEmpty @Size(max = 30) List<@Valid DoctorCredentialInput> credentials,
        @NotBlank @Size(min = 14, max = 128) String temporaryPassword) {
}
