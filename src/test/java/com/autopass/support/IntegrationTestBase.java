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
        "autopass.admin.password=admin-password-123",
        "autopass.grpc.port=0"   // contexts coexist in one JVM: never fight over a fixed port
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

    // ----- partners, drivers and charges -----

    /** Builds a valid, unique CNPJ (8 sequential digits + branch 0001 + the two check digits). */
    protected static String uniqueCnpj() {
        String base = String.valueOf(SEQUENCE.incrementAndGet()).substring(1) + "0001";   // 8 + 4 = 12 digits
        int first = cnpjDigit(base, new int[]{5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        int second = cnpjDigit(base + first, new int[]{6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        return base + first + second;
    }

    private static int cnpjDigit(String digits, int[] weights) {
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            sum += (digits.charAt(i) - '0') * weights[i];
        }
        int rest = sum % 11;
        return rest < 2 ? 0 : 11 - rest;
    }

    protected static String uniquePlate() {
        long n = SEQUENCE.incrementAndGet();
        return "" + (char) ('A' + n % 26) + (char) ('A' + (n / 26) % 26) + (char) ('A' + (n / 676) % 26)
                + (n / 17576) % 10 + (char) ('A' + (n / 175760) % 26) + (n / 7) % 10 + n % 10;
    }

    protected static String uniqueTagCode() {
        return "TAG-" + SEQUENCE.incrementAndGet();
    }

    protected record PartnerAccess(long id, String clientId, String secret, String token) {
    }

    protected record Driver(String email, String token, long userId, long walletId, long vehicleId,
                            long tagId, String tagCode) {
    }

    /** Admin creates a partner and the partner obtains an access token (OAuth2 client credentials). */
    protected PartnerAccess newPartner() throws Exception {
        String body = mockMvc.perform(withJson(post("/api/v1/partners"), adminToken(),
                        "{\"name\":\"Pedagio Teste\",\"document\":\"" + uniqueCnpj() + "\",\"partnerType\":\"TOLL\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.partner.id")).longValue();
        String clientId = JsonPath.read(body, "$.clientId");
        String secret = JsonPath.read(body, "$.clientSecret");
        return new PartnerAccess(id, clientId, secret, partnerToken(clientId, secret));
    }

    protected String partnerToken(String clientId, String secret) throws Exception {
        String body = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", clientId)
                        .param("client_secret", secret))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.access_token");
    }

    /** Registers a driver with one vehicle, one ACTIVE tag and the given wallet balance (0 = no top-up). */
    protected Driver newDriverWithTag(String balance) throws Exception {
        String email = uniqueEmail("driver");
        register(email, uniqueCpf()).andExpect(status().isCreated());
        String token = login(email, PASSWORD);
        long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        long walletId = jdbc.queryForObject("SELECT id FROM wallets WHERE user_id = ?", Long.class, userId);

        String vehicle = mockMvc.perform(withJson(post("/api/v1/vehicles"), token,
                        "{\"plate\":\"" + uniquePlate() + "\",\"model\":\"Gol\",\"brand\":\"VW\","
                                + "\"color\":\"Prata\",\"vehicleType\":\"CAR\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long vehicleId = ((Number) JsonPath.read(vehicle, "$.id")).longValue();

        String tagCode = uniqueTagCode();
        String tag = mockMvc.perform(withJson(post("/api/v1/vehicles/" + vehicleId + "/tags"), token,
                        "{\"code\":\"" + tagCode + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tagId = ((Number) JsonPath.read(tag, "$.id")).longValue();

        if (new java.math.BigDecimal(balance).signum() > 0) {
            mockMvc.perform(withJson(post("/api/v1/wallet/top-ups"), token, "{\"amount\":" + balance + "}"))
                    .andExpect(status().isCreated());
        }
        return new Driver(email, token, userId, walletId, vehicleId, tagId, tagCode);
    }

    protected java.math.BigDecimal balanceOf(long walletId) {
        return jdbc.queryForObject("SELECT balance FROM wallets WHERE id = ?", java.math.BigDecimal.class, walletId);
    }

    protected ResultActions charge(String partnerToken, String idempotencyKey, String tagCode, String amount,
                                   String externalReference) throws Exception {
        return mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", "Bearer " + partnerToken)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tagCode\":\"" + tagCode + "\",\"amount\":" + amount
                        + ",\"description\":\"Pedagio Praca 1\",\"externalReference\":\"" + externalReference + "\"}"));
    }

    protected static String uniqueKey() {
        return "key-" + java.util.UUID.randomUUID();
    }

    protected static String uniqueReference() {
        return "ref-" + SEQUENCE.incrementAndGet();
    }

    /** Runs {@code count} tasks released at the same instant and returns their results in order. */
    protected <T> java.util.List<T> runInParallel(int count,
                                                  java.util.function.IntFunction<java.util.concurrent.Callable<T>> factory)
            throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(count);
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(count);
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<T>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            java.util.concurrent.Callable<T> task = factory.apply(i);
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return task.call();
            }));
        }
        ready.await();
        go.countDown();
        java.util.List<T> results = new java.util.ArrayList<>();
        for (java.util.concurrent.Future<T> future : futures) {
            results.add(future.get());
        }
        pool.shutdown();
        return results;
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
