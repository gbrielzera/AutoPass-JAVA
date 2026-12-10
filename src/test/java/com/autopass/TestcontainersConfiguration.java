package com.autopass;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	MySQLContainer mysqlContainer() {
		// Flyway creates triggers (ledger immutability) as a non-SUPER user, which MySQL only allows
		// with binary logging when this variable is on.
		return new MySQLContainer(DockerImageName.parse("mysql:8.4"))
				.withCommand("--log-bin-trust-function-creators=1");
	}

}
