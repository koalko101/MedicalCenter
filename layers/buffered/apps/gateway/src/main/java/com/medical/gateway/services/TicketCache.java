package com.medical.gateway.services;

import java.time.Duration;
import java.util.List;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medical.gateway.dto.TicketDto;

import reactor.core.publisher.Mono;

@Component
public class TicketCache {
    private static final Duration TTL = Duration.ofMinutes(5);
    private final ReactiveStringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public TicketCache(ReactiveStringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public Mono<List<TicketDto>> get(String patientSubject) {
        return redis.opsForValue().get(key(patientSubject))
                .flatMap(json -> Mono.fromCallable(() -> objectMapper.readValue(json,
                        new TypeReference<List<TicketDto>>() { })))
                .onErrorResume(exception -> Mono.empty());
    }

    public Mono<Void> put(String patientSubject, List<TicketDto> tickets) {
        return Mono.fromCallable(() -> objectMapper.writeValueAsString(tickets))
                .flatMap(json -> redis.opsForValue().set(key(patientSubject), json, TTL))
                .then()
                .onErrorResume(exception -> Mono.empty());
    }

    public Mono<Void> evict(String patientSubject) {
        return redis.delete(key(patientSubject)).then().onErrorResume(exception -> Mono.empty());
    }

    private String key(String patientSubject) {
        return "gateway:tickets:patient:" + patientSubject;
    }
}
