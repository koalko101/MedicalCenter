package com.medical.gateway.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum UserRole {
    USER("user"),
    REGISTRAR("registrar");

    private String stringRole;


    UserRole(String role) {
        stringRole = role;
    }

    @JsonValue
    @Override
    public String toString() {
        return stringRole;
    }

    @JsonCreator
    public static UserRole toRole(String role) throws IllegalArgumentException {
        for (UserRole userRole : values()) {
            if (userRole.toString().equals(role)) {
                return userRole;
            }
        }
        throw new IllegalArgumentException("Неизвестная роль: " +  role);
    }
}
