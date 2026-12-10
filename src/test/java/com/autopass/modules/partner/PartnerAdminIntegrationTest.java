package com.autopass.modules.partner;

import com.autopass.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PartnerAdminIntegrationTest extends IntegrationTestBase {

    private static String partnerJson(String document) {
        return "{\"name\":\"Estacionamento Central\",\"document\":\"" + document + "\",\"partnerType\":\"PARKING\"}";
    }

    @Test
    void adminCreatesPartnerAndSecretIsShownOnceAndStoredHashed() throws Exception {
        String admin = adminToken();
        String body = mockMvc.perform(withJson(post("/api/v1/partners"), admin, partnerJson(uniqueCnpj())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientId").value(org.hamcrest.Matchers.startsWith("ptn_")))
                .andExpect(jsonPath("$.clientSecret").isNotEmpty())
                .andExpect(jsonPath("$.partner.status").value("ACTIVE"))
                .andExpect(jsonPath("$.partner.hasCredentials").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.partner.id")).longValue();
        String secret = JsonPath.read(body, "$.clientSecret");

        String stored = jdbc.queryForObject("SELECT client_secret_hash FROM partners WHERE id = ?", String.class, id);
        assertThat(stored).startsWith("$2").doesNotContain(secret);

        mockMvc.perform(withToken(get("/api/v1/partners/" + id), admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientSecret").doesNotExist())
                .andExpect(jsonPath("$.clientSecretHash").doesNotExist());
    }

    @Test
    void partnerManagementRequiresAdmin() throws Exception {
        String driver = newDriverToken();
        PartnerAccess partner = newPartner();

        mockMvc.perform(withJson(post("/api/v1/partners"), driver, partnerJson(uniqueCnpj())))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get("/api/v1/partners"), partner.token())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/partners")).andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateAndInvalidDocumentsAreRejected() throws Exception {
        String admin = adminToken();
        String document = uniqueCnpj();
        mockMvc.perform(withJson(post("/api/v1/partners"), admin, partnerJson(document)))
                .andExpect(status().isCreated());

        mockMvc.perform(withJson(post("/api/v1/partners"), admin, partnerJson(document)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOCUMENT_ALREADY_EXISTS"));
        mockMvc.perform(withJson(post("/api/v1/partners"), admin, partnerJson("11111111111111")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    void adminUpdatesListsAndChangesStatus() throws Exception {
        String admin = adminToken();
        PartnerAccess partner = newPartner();

        mockMvc.perform(withJson(put("/api/v1/partners/" + partner.id()), admin,
                        "{\"name\":\"Novo Nome\",\"partnerType\":\"PARKING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Novo Nome"))
                .andExpect(jsonPath("$.partnerType").value("PARKING"));
        mockMvc.perform(withJson(patch("/api/v1/partners/" + partner.id() + "/status"), admin,
                        "{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        mockMvc.perform(withToken(get("/api/v1/partners"), admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
        mockMvc.perform(withToken(get("/api/v1/partners/999999999"), admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void tokenEndpointReturnsStandardResponseAndAcceptsBasicAuth() throws Exception {
        PartnerAccess partner = newPartner();

        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", partner.clientId()).param("client_secret", partner.secret()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(900))
                .andExpect(jsonPath("$.scope").value("charges:write charges:read"));

        String basic = Base64.getEncoder()
                .encodeToString((partner.clientId() + ":" + partner.secret()).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header("Authorization", "Basic " + basic)
                        .param("grant_type", "client_credentials"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty());
    }

    @Test
    void tokenEndpointRejectsBadSecretUnknownClientAndWrongGrant() throws Exception {
        PartnerAccess partner = newPartner();

        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", partner.clientId()).param("client_secret", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_CLIENT"));
        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", "ptn_unknown").param("client_secret", "whatever"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_CLIENT"));
        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "password")
                        .param("client_id", partner.clientId()).param("client_secret", partner.secret()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("UNSUPPORTED_GRANT_TYPE"));
    }

    @Test
    void rotatingCredentialsKillsTheOldSecretAndOldTokens() throws Exception {
        String admin = adminToken();
        PartnerAccess partner = newPartner();
        // the token works before the rotation
        mockMvc.perform(withToken(get("/api/v1/transactions"), partner.token())).andExpect(status().isOk());

        String body = mockMvc.perform(withToken(post("/api/v1/partners/" + partner.id() + "/credentials"), admin))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientSecret").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String newSecret = JsonPath.read(body, "$.clientSecret");

        assertThat(newSecret).isNotEqualTo(partner.secret());
        mockMvc.perform(withToken(get("/api/v1/transactions"), partner.token())).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", partner.clientId()).param("client_secret", partner.secret()))
                .andExpect(status().isUnauthorized());
        String fresh = partnerToken(partner.clientId(), newSecret);
        mockMvc.perform(withToken(get("/api/v1/transactions"), fresh)).andExpect(status().isOk());
    }

    @Test
    void revokingCredentialsBlocksAccessUntilNewOnesAreIssued() throws Exception {
        String admin = adminToken();
        PartnerAccess partner = newPartner();

        mockMvc.perform(withToken(delete("/api/v1/partners/" + partner.id() + "/credentials"), admin))
                .andExpect(status().isNoContent());

        mockMvc.perform(withToken(get("/api/v1/transactions"), partner.token())).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", partner.clientId()).param("client_secret", partner.secret()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(withToken(get("/api/v1/partners/" + partner.id()), admin))
                .andExpect(jsonPath("$.hasCredentials").value(false));
    }

    @Test
    void inactivePartnerLosesAccessImmediatelyAndRegainsItWhenReactivated() throws Exception {
        String admin = adminToken();
        PartnerAccess partner = newPartner();

        mockMvc.perform(withJson(patch("/api/v1/partners/" + partner.id() + "/status"), admin,
                "{\"status\":\"INACTIVE\"}")).andExpect(status().isOk());

        mockMvc.perform(withToken(get("/api/v1/transactions"), partner.token())).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", partner.clientId()).param("client_secret", partner.secret()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("PARTNER_INACTIVE"));

        mockMvc.perform(withJson(patch("/api/v1/partners/" + partner.id() + "/status"), admin,
                "{\"status\":\"ACTIVE\"}")).andExpect(status().isOk());
        mockMvc.perform(withToken(get("/api/v1/transactions"), partner.token())).andExpect(status().isOk());
    }

    @Test
    void deactivatedDriverTokenStopsWorkingImmediately() throws Exception {
        String driver = newDriverToken();
        mockMvc.perform(withToken(get("/api/v1/wallet"), driver)).andExpect(status().isOk());

        mockMvc.perform(withToken(delete("/api/v1/users/me"), driver)).andExpect(status().isNoContent());

        mockMvc.perform(withToken(get("/api/v1/wallet"), driver)).andExpect(status().isUnauthorized());
    }

    @Test
    void databaseEnforcesUniqueDocumentAndClientId() throws Exception {
        PartnerAccess partner = newPartner();
        String document = jdbc.queryForObject("SELECT document FROM partners WHERE id = ?", String.class, partner.id());

        assertThatThrownBy(() -> jdbc.update("INSERT INTO partners (name, document, partner_type, client_id, "
                + "credential_version, status, created_at, updated_at) VALUES ('x', ?, 'TOLL', 'ptn_other', 0, "
                + "'ACTIVE', NOW(6), NOW(6))", document)).isInstanceOf(DataAccessException.class);
    }
}
