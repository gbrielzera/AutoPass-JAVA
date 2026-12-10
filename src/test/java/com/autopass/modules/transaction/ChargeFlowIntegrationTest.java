package com.autopass.modules.transaction;

import com.autopass.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChargeFlowIntegrationTest extends IntegrationTestBase {

    private long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    // ---------------------------------------------------------------- approval and ledger

    @Test
    void approvedChargeDebitsTheWalletAndLinksTheLedgerLine() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");

        MvcResult result = charge(partner.token(), uniqueKey(), driver.tagCode(), "18.50", uniqueReference())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.amount").value(18.5))
                .andExpect(jsonPath("$.tagCode").value(driver.tagCode()))
                .andExpect(jsonPath("$.partnerId").value(partner.id()))
                // a partner never learns the owner's wallet or balance
                .andExpect(jsonPath("$.walletId").doesNotExist())
                .andExpect(jsonPath("$.balance").doesNotExist())
                .andReturn();
        long transactionId = idOf(result);

        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("31.50");
        assertThat(count("SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ? AND type = 'DEBIT' "
                + "AND transaction_id = ? AND balance_before = 50.00 AND balance_after = 31.50",
                driver.walletId(), transactionId)).isEqualTo(1);
        mockMvc.perform(withToken(get("/api/v1/wallet"), driver.token()))
                .andExpect(jsonPath("$.balance").value(31.5));
    }

    // ---------------------------------------------------------------- idempotency

    @Test
    void retryWithTheSameKeyReturnsTheOriginalResultAndChargesOnce() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();
        String reference = uniqueReference();

        MvcResult first = charge(partner.token(), key, driver.tagCode(), "18.50", reference)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andReturn();
        MvcResult retry = charge(partner.token(), key, driver.tagCode(), "18.50", reference)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        assertThat(idOf(retry)).isEqualTo(idOf(first));
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("31.50");
        assertThat(count("SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ? AND type = 'DEBIT'",
                driver.walletId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE partner_id = ? AND idempotency_key = ?",
                partner.id(), key)).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentContentIsRefused() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();
        String reference = uniqueReference();
        charge(partner.token(), key, driver.tagCode(), "18.50", reference).andExpect(status().isCreated());

        charge(partner.token(), key, driver.tagCode(), "19.00", reference)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("IDEMPOTENCY_KEY_REUSED"));

        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("31.50");
    }

    @Test
    void idempotencyKeysAreScopedPerPartner() throws Exception {
        PartnerAccess first = newPartner();
        PartnerAccess second = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String sharedKey = uniqueKey();

        charge(first.token(), sharedKey, driver.tagCode(), "10.00", uniqueReference()).andExpect(status().isCreated());
        charge(second.token(), sharedKey, driver.tagCode(), "10.00", uniqueReference()).andExpect(status().isCreated());

        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("30.00");
    }

    @Test
    void anApprovedReferenceCannotBeChargedAgainUnderAnotherKey() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String reference = uniqueReference();
        charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", reference).andExpect(status().isCreated());

        charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", reference)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DUPLICATE_REFERENCE"));

        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("40.00");
    }

    // ---------------------------------------------------------------- rejections are recorded

    @Test
    void insufficientBalanceIsRecordedAndReplayedAndCanBeRetriedAfterATopUp() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("10.00");
        String key = uniqueKey();
        String reference = uniqueReference();

        MvcResult rejected = charge(partner.token(), key, driver.tagCode(), "18.50", reference)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andReturn();

        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("10.00");
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE id = ? AND status = 'REJECTED'",
                idOf(rejected))).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ? AND type = 'DEBIT'",
                driver.walletId())).isZero();

        MvcResult replay = charge(partner.token(), key, driver.tagCode(), "18.50", reference)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();
        assertThat(idOf(replay)).isEqualTo(idOf(rejected));

        // after topping up, the same reference may be charged again with a new key
        mockMvc.perform(withJson(post("/api/v1/wallet/top-ups"), driver.token(), "{\"amount\":20.00}"))
                .andExpect(status().isCreated());
        charge(partner.token(), uniqueKey(), driver.tagCode(), "18.50", reference)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("11.50");
    }

    @Test
    void unknownBlockedAndInactiveTagsAndVehiclesAreRejectedAndRecorded() throws Exception {
        PartnerAccess partner = newPartner();
        String admin = adminToken();

        MvcResult unknown = charge(partner.token(), uniqueKey(), "TAG-DOES-NOT-EXIST", "5.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.rejectionReason").value("TAG_NOT_FOUND"))
                .andReturn();
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE id = ? AND tag_id IS NULL AND wallet_id IS NULL",
                idOf(unknown))).isEqualTo(1);

        Driver blocked = newDriverWithTag("50.00");
        mockMvc.perform(withJson(patch("/api/v1/tags/" + blocked.tagId() + "/status"), admin,
                "{\"status\":\"BLOCKED\"}")).andExpect(status().isOk());
        charge(partner.token(), uniqueKey(), blocked.tagCode(), "5.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.rejectionReason").value("TAG_BLOCKED"));

        Driver inactiveTag = newDriverWithTag("50.00");
        mockMvc.perform(withJson(patch("/api/v1/tags/" + inactiveTag.tagId() + "/status"), inactiveTag.token(),
                "{\"status\":\"INACTIVE\"}")).andExpect(status().isOk());
        charge(partner.token(), uniqueKey(), inactiveTag.tagCode(), "5.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.rejectionReason").value("TAG_INACTIVE"));

        Driver inactiveVehicle = newDriverWithTag("50.00");
        mockMvc.perform(withToken(delete("/api/v1/vehicles/" + inactiveVehicle.vehicleId()), inactiveVehicle.token()))
                .andExpect(status().isNoContent());
        charge(partner.token(), uniqueKey(), inactiveVehicle.tagCode(), "5.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.rejectionReason").value("VEHICLE_INACTIVE"));

        for (Driver untouched : List.of(blocked, inactiveTag, inactiveVehicle)) {
            assertThat(balanceOf(untouched.walletId())).isEqualByComparingTo("50.00");
        }
    }

    // ---------------------------------------------------------------- concurrency

    @Test
    void twoConcurrentChargesOfFifteenOnTwentyApproveExactlyOne() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("20.00");

        List<Integer> statuses = runInParallel(2, i -> () ->
                charge(partner.token(), uniqueKey(), driver.tagCode(), "15.00", uniqueReference())
                        .andReturn().getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("5.00");
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE wallet_id = ? AND status = 'APPROVED'",
                driver.walletId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE wallet_id = ? AND status = 'REJECTED'",
                driver.walletId())).isEqualTo(1);
    }

    @Test
    void manyConcurrentChargesNeverOverdrawTheWallet() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("30.00");

        List<Integer> statuses = runInParallel(10, i -> () ->
                charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", uniqueReference())
                        .andReturn().getResponse().getStatus());

        assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(3);
        assertThat(statuses.stream().filter(s -> s == 422).count()).isEqualTo(7);
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("0.00");
        assertThat(count("SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ? AND type = 'DEBIT'",
                driver.walletId())).isEqualTo(3);
    }

    @Test
    void concurrentRetriesOfTheSameRequestChargeExactlyOnce() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();
        String reference = uniqueReference();

        List<MvcResult> results = runInParallel(6, i -> () ->
                charge(partner.token(), key, driver.tagCode(), "10.00", reference).andReturn());

        for (MvcResult result : results) {
            assertThat(result.getResponse().getStatus()).isEqualTo(201);
        }
        assertThat(results.stream().map(r -> {
            try {
                return idOf(r);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).distinct().count()).isEqualTo(1);
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("40.00");
        assertThat(count("SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ? AND type = 'DEBIT'",
                driver.walletId())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE partner_id = ? AND idempotency_key = ?",
                partner.id(), key)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- authentication and input

    @Test
    void chargesRequireAPartnerTokenWithTheChargeScope() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");

        mockMvc.perform(post("/api/v1/transactions").header("Idempotency-Key", uniqueKey())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        charge(driver.token(), uniqueKey(), driver.tagCode(), "5.00", uniqueReference())
                .andExpect(status().isForbidden());
        charge(adminToken(), uniqueKey(), driver.tagCode(), "5.00", uniqueReference())
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get("/api/v1/wallet"), partner.token())).andExpect(status().isForbidden());
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("50.00");
    }

    @Test
    void invalidRequestsAreRejectedBeforeAnythingIsRecorded() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String body = "{\"tagCode\":\"" + driver.tagCode() + "\",\"amount\":5.00,\"externalReference\":\"r-1\"}";

        mockMvc.perform(withJson(post("/api/v1/transactions"), partner.token(), body))   // no Idempotency-Key
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        mockMvc.perform(withJson(post("/api/v1/transactions"), partner.token(), body).header("Idempotency-Key", "short"))
                .andExpect(status().isBadRequest());
        for (String amount : new String[]{"0", "-5", "1.234", "10000.01", "null"}) {
            charge(partner.token(), uniqueKey(), driver.tagCode(), amount, uniqueReference())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        }
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE partner_id = ?", partner.id())).isZero();
    }

    // ---------------------------------------------------------------- who can see what

    @Test
    void eachRoleOnlySeesItsOwnTransactions() throws Exception {
        PartnerAccess partnerA = newPartner();
        PartnerAccess partnerB = newPartner();
        Driver driver = newDriverWithTag("100.00");
        Driver otherDriver = newDriverWithTag("100.00");
        String admin = adminToken();

        long fromA = idOf(charge(partnerA.token(), uniqueKey(), driver.tagCode(), "10.00", uniqueReference())
                .andExpect(status().isCreated()).andReturn());
        charge(partnerB.token(), uniqueKey(), driver.tagCode(), "20.00", uniqueReference())
                .andExpect(status().isCreated());
        charge(partnerA.token(), uniqueKey(), otherDriver.tagCode(), "5.00", uniqueReference())
                .andExpect(status().isCreated());

        // partner: only its own, and another partner's transaction looks like it does not exist
        mockMvc.perform(withToken(get("/api/v1/transactions/" + fromA), partnerA.token()))
                .andExpect(status().isOk());
        mockMvc.perform(withToken(get("/api/v1/transactions/" + fromA), partnerB.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(withToken(get("/api/v1/transactions"), partnerA.token()))
                .andExpect(jsonPath("$.totalElements").value(2));
        // a partner cannot widen its view with the admin-only filter
        mockMvc.perform(withToken(get("/api/v1/transactions?partnerId=" + partnerB.id()), partnerA.token()))
                .andExpect(jsonPath("$.totalElements").value(2));

        // driver: only charges against their own wallet
        mockMvc.perform(withToken(get("/api/v1/transactions"), driver.token()))
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(withToken(get("/api/v1/transactions/" + fromA), driver.token()))
                .andExpect(status().isOk());
        mockMvc.perform(withToken(get("/api/v1/transactions/" + fromA), otherDriver.token()))
                .andExpect(status().isNotFound());

        // admin: everything, with filters
        mockMvc.perform(withToken(get("/api/v1/transactions/" + fromA), admin)).andExpect(status().isOk());
        mockMvc.perform(withToken(get("/api/v1/transactions?partnerId=" + partnerB.id()), admin))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].amount").value(20.0));
    }

    @Test
    void historyCanBeFilteredByStatusAndPeriod() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("15.00");
        charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", uniqueReference()).andExpect(status().isCreated());
        charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity());
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        mockMvc.perform(withToken(get("/api/v1/transactions?status=APPROVED"), partner.token()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(withToken(get("/api/v1/transactions?status=REJECTED"), partner.token()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(withToken(get("/api/v1/transactions?from=" + today + "&to=" + today), partner.token()))
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(withToken(get("/api/v1/transactions?from=" + today.plusDays(1)), partner.token()))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(withToken(get("/api/v1/transactions?to=" + today.minusDays(1)), partner.token()))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(withToken(get("/api/v1/transactions?page=0&size=1"), partner.token()))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    // ---------------------------------------------------------------- database guarantees

    @Test
    void theDatabaseItselfRefusesDuplicateKeysAndDoubleApprovals() throws Exception {
        PartnerAccess partner = newPartner();
        String insert = "INSERT INTO transactions (external_reference, idempotency_key, request_hash, partner_id, "
                + "tag_code, amount, status, created_at) VALUES (?, ?, 'h', ?, 'TAG-X', 5.00, ?, NOW(6))";

        jdbc.update(insert, "ref-a", "key-aaaaaaaa", partner.id(), "APPROVED");

        // same idempotency key
        assertThatThrownBy(() -> jdbc.update(insert, "ref-b", "key-aaaaaaaa", partner.id(), "REJECTED"))
                .isInstanceOf(DataAccessException.class);
        // same reference approved a second time
        assertThatThrownBy(() -> jdbc.update(insert, "ref-a", "key-bbbbbbbb", partner.id(), "APPROVED"))
                .isInstanceOf(DataAccessException.class);
        // but a rejected attempt for an approved reference is allowed to exist
        jdbc.update(insert, "ref-a", "key-cccccccc", partner.id(), "REJECTED");
        // and a non-positive amount never gets in
        assertThatThrownBy(() -> jdbc.update("INSERT INTO transactions (external_reference, idempotency_key, "
                + "request_hash, partner_id, tag_code, amount, status, created_at) "
                + "VALUES ('ref-z', 'key-zzzzzzzz', 'h', ?, 'TAG-X', 0.00, 'REJECTED', NOW(6))", partner.id()))
                .isInstanceOf(DataAccessException.class);
    }
}
