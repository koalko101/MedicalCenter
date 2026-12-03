package com.medical.sensitive_data_repository.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain storageSecurity(HttpSecurity http,
            Converter<Jwt, AbstractAuthenticationToken> roleConverter,
            @Value("${app.security.csrf-enabled:false}") boolean csrfEnabled) throws Exception {
        if (csrfEnabled) {
            http.csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"));
        } else {
            http.csrf(csrf -> csrf.disable());
        }

        return http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/cards").hasRole("MEDICAL_ADMIN")
                        .requestMatchers("/api/v1/cards/**").hasRole("DOCTOR")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter)))
                .build();
    }

    @Bean
    Converter<Jwt, AbstractAuthenticationToken> storageRoleConverter() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        return jwt -> {
            List<GrantedAuthority> authorities = new ArrayList<>();
            Collection<GrantedAuthority> converted = scopes.convert(jwt);
            if (converted != null) authorities.addAll(converted);
            Object claim = jwt.getClaims().get("realm_access");
            if (claim instanceof Map<?, ?> realmAccess && realmAccess.get("roles") instanceof Collection<?> roles) {
                roles.stream().filter(String.class::isInstance).map(String.class::cast)
                        .map(role -> new SimpleGrantedAuthority("ROLE_" + role.toUpperCase()))
                        .forEach(authorities::add);
            }
            return new JwtAuthenticationToken(jwt, List.copyOf(authorities), jwt.getSubject());
        };
    }
}
