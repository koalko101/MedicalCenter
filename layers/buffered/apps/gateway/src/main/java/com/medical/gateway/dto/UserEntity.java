package com.medical.gateway.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.relational.core.mapping.Table;

import lombok.Data;

@Data
@Table("users")
public class UserEntity {
    
    @Id
    private Long id;

    private String lastName;
    private String firstName;
    private String middleName;
    private String phone;
    private String email;

    private UserRole userRole;

    private LocalDate birthDate;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;
    
    public UserDto toDto() {
        UserDto dto = new UserDto();

        dto.setId(id);
        dto.setFirstName(firstName);
        dto.setLastName(lastName);
        dto.setMiddleName(middleName);
        dto.setPhone(phone);
        dto.setEmail(email);
        dto.setRole(userRole);
        dto.setBirthDate(birthDate);
        dto.setCreatedAt(createdAt);
        dto.setUpdatedAt(updatedAt);

        return dto;
    }

}
