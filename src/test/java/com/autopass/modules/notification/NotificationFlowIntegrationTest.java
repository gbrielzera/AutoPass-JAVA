package com.autopass.modules.notification;

import com.autopass.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

import java.time.Duration;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationFlowIntegrationTest extends IntegrationTestBase {

    /** The listener runs on another thread after commit, so tests wait for its effect. */
    private static <T> T eventually(Supplier<T> value, java.util.function.Predicate<T> ready) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        T current = value.get();
        while (!ready.test(current) && System.nanoTime() < deadline) {
            Thread.sleep(50);
            current = value.get();
        }
        return current;
    }

    private int notificationCount(long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, userId);
    }

    @Test
    void anApprovedChargeNotifiesTheDriverAsynchronously() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");

        charge(partner.token(), uniqueKey(), driver.tagCode(), "18.50", uniqueReference())
                .andExpect(status().isCreated());

        assertThat(eventually(() -> notificationCount(driver.userId()), c -> c == 1)).isEqualTo(1);
        eventually(() -> jdbc.queryForObject(
                "SELECT status FROM notifications WHERE user_id = ?", String.class, driver.userId()),
                "SENT"::equals);

        mockMvc.perform(withToken(get("/api/v1/notifications"), driver.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("CHARGE_APPROVED"))
                .andExpect(jsonPath("$.content[0].status").value("SENT"))
                .andExpect(jsonPath("$.content[0].message").value(org.hamcrest.Matchers.containsString("18,50")))
                .andExpect(jsonPath("$.content[0].readAt").doesNotExist());
    }

    @Test
    void aRejectedChargeNotifiesWithTheReasonButAnUnknownTagNotifiesNobody() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("5.00");

        charge(partner.token(), uniqueKey(), driver.tagCode(), "18.50", uniqueReference())
                .andExpect(status().isUnprocessableEntity());
        // wait for the asynchronous notification first, so the baseline below is stable
        assertThat(eventually(() -> notificationCount(driver.userId()), c -> c == 1)).isEqualTo(1);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM notifications", Integer.class);
        charge(partner.token(), uniqueKey(), "TAG-DOES-NOT-EXIST", "5.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(withToken(get("/api/v1/notifications"), driver.token()))
                .andExpect(jsonPath("$.content[0].type").value("CHARGE_REJECTED"))
                .andExpect(jsonPath("$.content[0].message")
                        .value(org.hamcrest.Matchers.containsString("Saldo insuficiente")));
        Thread.sleep(300);   // give a wrongly published event time to show up
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications", Integer.class)).isEqualTo(before);
    }

    @Test
    void replayingARequestDoesNotNotifyAgain() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();
        String reference = uniqueReference();

        charge(partner.token(), key, driver.tagCode(), "10.00", reference).andExpect(status().isCreated());
        charge(partner.token(), key, driver.tagCode(), "10.00", reference).andExpect(status().isCreated());
        eventually(() -> notificationCount(driver.userId()), c -> c >= 1);
        Thread.sleep(300);

        assertThat(notificationCount(driver.userId())).isEqualTo(1);
    }

    @Test
    void aFailedChargeTransactionLeavesNoNotificationBehind() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();

        charge(partner.token(), key, driver.tagCode(), "10.00", uniqueReference()).andExpect(status().isCreated());
        // same key, other content: refused before anything is decided, so nothing is published
        charge(partner.token(), key, driver.tagCode(), "11.00", uniqueReference())
                .andExpect(status().isUnprocessableEntity());
        eventually(() -> notificationCount(driver.userId()), c -> c >= 1);
        Thread.sleep(300);

        assertThat(notificationCount(driver.userId())).isEqualTo(1);
    }

    @Test
    void driversSeeOnlyTheirOwnNotificationsAndCanMarkThemRead() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        Driver other = newDriverWithTag("50.00");
        charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", uniqueReference())
                .andExpect(status().isCreated());
        eventually(() -> notificationCount(driver.userId()), c -> c == 1);
        long id = jdbc.queryForObject("SELECT id FROM notifications WHERE user_id = ?", Long.class, driver.userId());

        mockMvc.perform(withToken(get("/api/v1/notifications"), other.token()))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(withToken(patch("/api/v1/notifications/" + id + "/read"), other.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(withToken(get("/api/v1/notifications?unreadOnly=true"), driver.token()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(withToken(patch("/api/v1/notifications/" + id + "/read"), driver.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").isNotEmpty());
        mockMvc.perform(withToken(get("/api/v1/notifications?unreadOnly=true"), driver.token()))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(withToken(get("/api/v1/notifications"), driver.token()))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void notificationsAreForDriversOnly() throws Exception {
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(withToken(get("/api/v1/notifications"), newPartner().token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get("/api/v1/notifications"), adminToken())).andExpect(status().isForbidden());
    }

    @Test
    void theDatabaseAllowsOnlyOneNotificationOfATypePerCharge() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        long transactionId = ((Number) com.jayway.jsonpath.JsonPath.read(
                charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", uniqueReference())
                        .andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        eventually(() -> notificationCount(driver.userId()), c -> c == 1);

        assertThatThrownBy(() -> jdbc.update("INSERT INTO notifications (user_id, transaction_id, type, title, "
                + "message, status, created_at) VALUES (?, ?, 'CHARGE_APPROVED', 't', 'm', 'PENDING', NOW(6))",
                driver.userId(), transactionId)).isInstanceOf(DataAccessException.class);
    }
}
