package com.autopass.common;

import com.autopass.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FoundationIntegrationTest extends IntegrationTestBase {

    @Test
    void contextLoadsAndSchemaMatchesEntities() {
        // Hibernate runs with ddl-auto=validate, so a successful startup proves the Flyway schema
        // matches the mapped entities.
        assertThat(mockMvc).isNotNull();
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void openApiDocsArePublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void protectedEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/anything")).andExpect(status().isUnauthorized());
    }

    @Test
    void flywayCreatedCoreTables() {
        Integer tables = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = DATABASE() AND table_name IN ('users', 'wallets', 'vehicles', 'tags')",
                Integer.class);
        assertThat(tables).isEqualTo(4);
    }
}
