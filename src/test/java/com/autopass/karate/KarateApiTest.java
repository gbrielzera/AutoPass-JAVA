package com.autopass.karate;

import com.autopass.TestcontainersConfiguration;
import com.intuit.karate.Results;
import com.intuit.karate.Runner;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the real application on a random port (with a Testcontainers MySQL) and runs the Karate
 * scenarios in {@code src/test/resources/karate} against it over HTTP.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {
        "autopass.admin.email=admin@karate.test",
        "autopass.admin.password=karate-admin-123",
        "autopass.grpc.port=0"
})
class KarateApiTest {

    @LocalServerPort
    int port;

    @Test
    void apiScenarios() {
        System.setProperty("baseUrl", "http://localhost:" + port);
        System.setProperty("adminEmail", "admin@karate.test");
        System.setProperty("adminPassword", "karate-admin-123");

        Results results = Runner.path("classpath:karate")
                .reportDir("target/karate-reports")
                .parallel(1);

        assertThat(results.getFailCount())
                .as("failed Karate scenarios:%n%s", results.getErrorMessages())
                .isZero();
    }
}
