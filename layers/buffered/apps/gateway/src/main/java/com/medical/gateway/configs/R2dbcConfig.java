package com.medical.gateway.configs;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import java.util.List;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.r2dbc.convert.R2dbcCustomConversions;
import org.springframework.data.r2dbc.dialect.DialectResolver;
import org.springframework.data.r2dbc.dialect.R2dbcDialect;

import com.medical.gateway.dto.UserRole;

import io.r2dbc.spi.ConnectionFactory;

@Configuration
public class R2dbcConfig {
    
    @Bean
    public R2dbcCustomConversions r2dbcCustomConversions(ConnectionFactory connectionFactory) {
        R2dbcDialect dialect = DialectResolver.getDialect(connectionFactory);
        return R2dbcCustomConversions.of(dialect, List.of(
                new UserRoleWritingConverter(),
                new UserRoleReadingConverter()));
    }

    @WritingConverter
    static class UserRoleWritingConverter implements Converter<UserRole, String> {

        @Override
        public String convert(UserRole role) {
            return role.toString();
        }
        
    }

    @ReadingConverter
    static class UserRoleReadingConverter implements Converter<String, UserRole> {

        @Override
        public UserRole convert(String roleName) {
            return UserRole.toRole(roleName);
        }

        

    }

}
