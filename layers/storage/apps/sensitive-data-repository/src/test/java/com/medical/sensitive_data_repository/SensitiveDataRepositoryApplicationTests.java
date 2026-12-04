package com.medical.sensitive_data_repository;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "app.s3.endpoint=http://localhost:9000",
        "app.s3.access-key=test",
        "app.s3.secret-key=test",
        "spring.flyway.enabled=false",
        "management.endpoint.health.group.readiness.include=readinessState,storageDependencies"
})
class SensitiveDataRepositoryApplicationTests {

    @Test
    void contextLoads() {
    }
}