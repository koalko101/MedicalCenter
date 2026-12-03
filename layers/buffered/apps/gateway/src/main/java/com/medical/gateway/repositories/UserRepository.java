package com.medical.gateway.repositories;

import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.stereotype.Repository;

import com.medical.gateway.dto.UserEntity;

import reactor.core.publisher.Mono;

@Repository
public interface UserRepository extends ReactiveCrudRepository<UserEntity, Long> {
    

    @Query("SELECT 1 FROM users WHERE email = :email")
    public Mono<Boolean> userExistsByEmail(String email);


    @Query("SELECT 1 FROM users WHERE phone = :phone")
    public Mono<Boolean> userExistsByPhone(String phone);

    @Modifying
    @Query("INSERT INTO users() VALUES")
    public Mono<UserEntity> insertUser(String firstName, String lastName, String middleName, String phone);


}
