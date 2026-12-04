package com.medical.sensitive_data_repository.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.ReactiveHealthIndicator;
import org.springframework.stereotype.Component;

import com.medical.sensitive_data_repository.vault.VaultKeyStore;

import reactor.core.publisher.Mono;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Component("storageDependencies")
public class StorageDependenciesHealthIndicator implements ReactiveHealthIndicator {
    private final S3AsyncClient s3;
    private final VaultKeyStore vault;
    private final String bucket;
    private final boolean createBucketIfMissing;

    public StorageDependenciesHealthIndicator(S3AsyncClient s3, VaultKeyStore vault,
            @Value("${app.s3.bucket}") String bucket,
            @Value("${app.s3.create-bucket-if-missing:false}") boolean createBucketIfMissing) {
        this.s3 = s3;
        this.vault = vault;
        this.bucket = bucket;
        this.createBucketIfMissing = createBucketIfMissing;
    }

    @Override
    public Mono<Health> health() {
        return verifyBucket()
                .then(vault.verifyAvailable())
                .thenReturn(Health.up().build())
                .onErrorResume(error -> Mono.just(Health.down(error).build()));
    }

    private Mono<Void> verifyBucket() {
        return Mono.fromFuture(() -> s3.headBucket(HeadBucketRequest.builder().bucket(bucket)
                        .overrideConfiguration(config -> config.apiCallAttemptTimeout(Duration.ofSeconds(2))
                                .apiCallTimeout(Duration.ofSeconds(3)))
                        .build()))
                .then()
                .onErrorResume(S3Exception.class, error -> {
                    if (!createBucketIfMissing || error.statusCode() != 404) {
                        return Mono.error(error);
                    }
                    return Mono.fromFuture(() -> s3.createBucket(
                            CreateBucketRequest.builder().bucket(bucket)
                                    .overrideConfiguration(config -> config
                                            .apiCallAttemptTimeout(Duration.ofSeconds(2))
                                            .apiCallTimeout(Duration.ofSeconds(3)))
                                    .build()))
                            .then()
                            .onErrorResume(S3Exception.class, createError -> {
                                if (createError.statusCode() != 409) {
                                    return Mono.error(createError);
                                }
                                return Mono.fromFuture(() -> s3.headBucket(
                                        HeadBucketRequest.builder().bucket(bucket)
                                                .overrideConfiguration(config -> config
                                                        .apiCallAttemptTimeout(Duration.ofSeconds(2))
                                                        .apiCallTimeout(Duration.ofSeconds(3)))
                                                .build())).then();
                            });
                });
    }
}
