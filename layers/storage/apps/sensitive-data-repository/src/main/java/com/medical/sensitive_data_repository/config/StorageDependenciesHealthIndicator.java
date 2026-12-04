package com.medical.sensitive_data_repository.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.ReactiveHealthIndicator;
import org.springframework.stereotype.Component;

import com.medical.sensitive_data_repository.vault.VaultKeyStore;

import reactor.core.publisher.Mono;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;

@Component("storageDependencies")
public class StorageDependenciesHealthIndicator implements ReactiveHealthIndicator {
    private final S3AsyncClient s3;
    private final VaultKeyStore vault;
    private final String bucket;

    public StorageDependenciesHealthIndicator(S3AsyncClient s3, VaultKeyStore vault,
            @Value("${app.s3.bucket}") String bucket) {
        this.s3 = s3;
        this.vault = vault;
        this.bucket = bucket;
    }

    @Override
    public Mono<Health> health() {
        return Mono.fromFuture(() -> s3.headBucket(HeadBucketRequest.builder().bucket(bucket)
                        .overrideConfiguration(config -> config.apiCallAttemptTimeout(Duration.ofSeconds(2))
                                .apiCallTimeout(Duration.ofSeconds(3)))
                        .build()))
                .then(vault.verifyAvailable())
                .thenReturn(Health.up().build())
                .onErrorResume(error -> Mono.just(Health.down(error).build()));
    }
}
