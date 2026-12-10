package com.autopass.support;

import com.autopass.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.concurrent.atomic.AtomicLong;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared configuration for integration tests. Every subclass uses the exact same Spring context
 * (and therefore a single MySQL container), which keeps the suite fast.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "autopass.admin.email=admin@autopass.test",
        "autopass.admin.password=admin-password-123"
})
public abstract class IntegrationTestBase {

    protected static final String PASSWORD = "senha-segura";
    protected static final String ADMIN_EMAIL = "admin@autopass.test";
    protected static final String ADMIN_PASSWORD = "admin-password-123";

    private static final AtomicLong SEQUENCE = new AtomicLong(100_000_000L);

    @Autowired protected MockMvc mockMvc;
    @Autowired protected JdbcTemplate jdbc;

    protected static String uniqueEmail(String prefix) {
        return prefix + "-" + SEQUENCE.incrementAndGet() + "@example.com";
    }

    /** Builds a valid, unique CPF (9 sequential digits plus the two check digits). */
    protected static String uniqueCpf() {
        String base = String.valueOf(SEQUENCE.incrementAndGet());
        int first = checkDigit(base, 10);
        int second = checkDigit(base + first, 11);
        return base + first + second;
    }

    private static int checkDigit(String digits, int weightStart) {
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            sum += (digits.charAt(i) - '0') * (weightStart - i);
        }
        int rest = (sum * 10) % 11;
        return rest == 10 ? 0 : rest;
    }

    protected ResultActions register(String email, String cpf) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Maria Silva\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                        + "\",\"cpf\":\"" + cpf + "\"}"));
    }

    /** Registers a brand new driver and returns a bearer token for it. */
    protected String newDriverToken() throws Exception {
        String email = uniqueEmail("driver");
        register(email, uniqueCpf()).andExpect(status().isCreated());
        return login(email, PASSWORD);
    }

    protected String adminToken() throws Exception {
        return login(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    protected String login(String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    protected static MockHttpServletRequestBuilder withJson(MockHttpServletRequestBuilder builder, String token,
                                                            String json) {
        return builder.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    protected static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token);
    }
}
