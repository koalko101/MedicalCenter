package com.medical.sensitive_data_repository.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;
import java.time.Duration;

import com.medical.sensitive_data_repository.vault.VaultKeyStore;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;

@Component("storageDependencies")
public class StorageDependenciesHealthIndicator implements HealthIndicator {
    private final S3Client s3;
    private final VaultKeyStore vault;
    private final String bucket;

    public StorageDependenciesHealthIndicator(S3Client s3, VaultKeyStore vault,
            @Value("${app.s3.bucket}") String bucket) {
        this.s3 = s3;
        this.vault = vault;
        this.bucket = bucket;
    }

    @Override
    public Health health() {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket)
                    .overrideConfiguration(config -> config
                            .apiCallAttemptTimeout(Duration.ofSeconds(2))
                            .apiCallTimeout(Duration.ofSeconds(3)))
                    .build());
            vault.verifyAvailable();
            return Health.up().build();
        } catch (RuntimeException exception) {
            return Health.down(exception).build();
        }
    }
}
