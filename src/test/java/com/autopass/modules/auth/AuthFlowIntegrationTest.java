package com.autopass.modules.auth;

import com.autopass.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthFlowIntegrationTest extends IntegrationTestBase {

    @Test
    void registerLoginAndFetchProfile() throws Exception {
        String email = uniqueEmail("flow");
        register(email, uniqueCpf())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("DRIVER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        Integer wallets = jdbc.queryForObject(
                "SELECT COUNT(*) FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.email = ?",
                Integer.class, email);
        assertThat(wallets).isEqualTo(1);

        String token = login(email, PASSWORD);

        mockMvc.perform(withToken(get("/api/v1/auth/me"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void duplicateEmailIsRejectedWithConflict() throws Exception {
        String email = uniqueEmail("dup");
        register(email, uniqueCpf()).andExpect(status().isCreated());

        register(email, uniqueCpf())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void invalidPayloadReturnsValidationDetails() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"not-an-email\",\"password\":\"123\",\"cpf\":\"111\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details").isNotEmpty());
    }

    @Test
    void wrongPasswordReturnsUnauthorized() throws Exception {
        String email = uniqueEmail("wrongpw");
        register(email, uniqueCpf()).andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"outra-senha\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_CREDENTIALS"));
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/users/me"), "not.a.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateProfileAndDeactivateAccount() throws Exception {
        String email = uniqueEmail("profile");
        register(email, uniqueCpf()).andExpect(status().isCreated());
        String token = login(email, PASSWORD);

        mockMvc.perform(withJson(put("/api/v1/users/me"), token,
                        "{\"name\":\"Novo Nome\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Novo Nome"));

        mockMvc.perform(withToken(delete("/api/v1/users/me"), token))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ACCOUNT_DISABLED"));
    }
}
