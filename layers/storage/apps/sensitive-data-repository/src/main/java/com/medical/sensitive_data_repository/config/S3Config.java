package com.medical.sensitive_data_repository.config;

import java.net.URI;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.nio.netty.NettyNioAsyncHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.multipart.MultipartConfiguration;

@Configuration
public class S3Config {
    private static final long PART_SIZE = 16L * 1024 * 1024;

    @Bean(destroyMethod = "close")
    S3AsyncClient s3AsyncClient(@Value("${app.s3.endpoint}") String endpoint,
            @Value("${app.s3.region}") String region,
            @Value("${app.s3.access-key}") String accessKey,
            @Value("${app.s3.secret-key}") String secretKey) {
        return S3AsyncClient.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .httpClientBuilder(NettyNioAsyncHttpClient.builder()
                        .maxConcurrency(32)
                        .maxPendingConnectionAcquires(256)
                        .connectionTimeout(Duration.ofSeconds(3))
                        .readTimeout(Duration.ofMinutes(2)))
                .multipartEnabled(true)
                .multipartConfiguration(MultipartConfiguration.builder()
                        .thresholdInBytes(PART_SIZE)
                        .minimumPartSizeInBytes(PART_SIZE)
                        .apiCallBufferSizeInBytes(2 * PART_SIZE)
                        .build())
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallAttemptTimeout(Duration.ofMinutes(15))
                        .apiCallTimeout(Duration.ofHours(1))
                        .build())
                .build();
    }
}
