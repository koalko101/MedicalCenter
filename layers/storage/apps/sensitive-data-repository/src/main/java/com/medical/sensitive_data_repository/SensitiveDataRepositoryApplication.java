package com.medical.sensitive_data_repository;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

import com.medical.sensitive_data_repository.config.WebClientConfig;

@Import(WebClientConfig.class)
@SpringBootApplication
public class SensitiveDataRepositoryApplication {

	public static void main(String[] args) {
		SpringApplication.run(SensitiveDataRepositoryApplication.class, args);
	}

}
