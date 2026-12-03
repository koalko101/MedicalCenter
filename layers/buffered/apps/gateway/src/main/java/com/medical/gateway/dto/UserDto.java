package com.medical.gateway.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;


import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class UserDto {
    
    private Long id;

    @NotBlank
    @Size(max = 255, message = "Фамилия пользователя слишком длинная")
    private String lastName;

    @NotBlank
    @Size(max = 255, message = "Имя пользователя слишком длинное")
    private String firstName;

    @NotBlank
    @Size(max = 255, message = "Отчество пользователя слишком длинное")
    private String middleName;

    @NotBlank
    @Email(message = "Не верный формат email")
    private String email;

    @NotBlank
    @Pattern(regexp = "^\\+[1-9]\\d{1,14}$", message = "Не верный формат телефона")
    private String phone;

    @NotNull
    private UserRole role = UserRole.USER;

    @NotNull
    private LocalDate birthDate;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    
    public UserEntity toEntity() {
        UserEntity entity = new UserEntity();

        entity.setFirstName(firstName);
        entity.setLastName(lastName);
        entity.setMiddleName(middleName);
        entity.setUserRole(role);
        entity.setPhone(phone);
        entity.setEmail(email);
        entity.setBirthDate(birthDate);
        entity.setCreatedAt(createdAt);
        entity.setUpdatedAt(updatedAt);

        return entity;
    }

}
