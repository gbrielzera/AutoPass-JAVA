package com.autopass.modules.wallet;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.wallet.service.WalletService;
import com.autopass.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WalletFlowIntegrationTest extends IntegrationTestBase {

    @Autowired WalletService walletService;

    private record Driver(String email, String token, long walletId) {
    }

    private Driver newDriver() throws Exception {
        String email = uniqueEmail("wallet");
        register(email, uniqueCpf()).andExpect(status().isCreated());
        Long walletId = jdbc.queryForObject(
                "SELECT w.id FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.email = ?", Long.class, email);
        return new Driver(email, login(email, PASSWORD), walletId);
    }

    private void topUp(Driver driver, String amount) throws Exception {
        mockMvc.perform(withJson(post("/api/v1/wallet/top-ups"), driver.token(), "{\"amount\":" + amount + "}"))
                .andExpect(status().isCreated());
    }

    private BigDecimal balanceOf(long walletId) {
        return jdbc.queryForObject("SELECT balance FROM wallets WHERE id = ?", BigDecimal.class, walletId);
    }

    /** Runs the tasks at the same instant and returns the error code of each (null when it succeeded). */
    private List<ErrorCode> runConcurrently(int threads, Callable<Void> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<ErrorCode>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    task.call();
                    return null;
                } catch (BusinessException e) {
                    return e.getCode();
                }
            }));
        }
        ready.await();
        go.countDown();
        List<ErrorCode> results = new ArrayList<>();
        for (Future<ErrorCode> future : futures) {
            results.add(future.get());
        }
        pool.shutdown();
        return results;
    }

    @Test
    void newWalletStartsAtZeroAndTopUpUpdatesBalanceAndHistory() throws Exception {
        Driver driver = newDriver();
        mockMvc.perform(withToken(get("/api/v1/wallet"), driver.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(0.0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(withJson(post("/api/v1/wallet/top-ups"), driver.token(), "{\"amount\":25.50}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CREDIT"))
                .andExpect(jsonPath("$.balanceBefore").value(0.0))
                .andExpect(jsonPath("$.balanceAfter").value(25.5))
                .andExpect(jsonPath("$.description").value("Recarga simulada (fictícia)"));
        topUp(driver, "4.50");

        mockMvc.perform(withToken(get("/api/v1/wallet"), driver.token()))
                .andExpect(jsonPath("$.balance").value(30.0));
        mockMvc.perform(withToken(get("/api/v1/wallet/transactions"), driver.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(30.0))   // newest first
                .andExpect(jsonPath("$.content[1].balanceAfter").value(25.5));
    }

    @Test
    void invalidTopUpAmountsAreRejected() throws Exception {
        Driver driver = newDriver();
        for (String amount : new String[]{"0", "-10", "5000.01", "1.234", "null"}) {
            mockMvc.perform(withJson(post("/api/v1/wallet/top-ups"), driver.token(), "{\"amount\":" + amount + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        }
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("0");
    }

    @Test
    void walletEndpointsRequireTheDriverRole() throws Exception {
        mockMvc.perform(get("/api/v1/wallet")).andExpect(status().isUnauthorized());
        mockMvc.perform(withToken(get("/api/v1/wallet"), adminToken())).andExpect(status().isForbidden());
    }

    @Test
    void twoConcurrentDebitsOfFifteenOnTwentyApproveExactlyOne() throws Exception {
        Driver driver = newDriver();
        topUp(driver, "20.00");

        List<ErrorCode> results = runConcurrently(2,
                () -> {
                    walletService.debit(driver.walletId(), new BigDecimal("15.00"), "Pedágio", null);
                    return null;
                });

        assertThat(results).containsExactlyInAnyOrder(null, ErrorCode.INSUFFICIENT_BALANCE);
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("5.00");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ? AND type = 'DEBIT'",
                Integer.class, driver.walletId())).isEqualTo(1);
    }

    @Test
    void manyConcurrentDebitsNeverOverdrawTheWalletAndTheLedgerStaysConsistent() throws Exception {
        Driver driver = newDriver();
        topUp(driver, "10.00");

        List<ErrorCode> results = runConcurrently(25,
                () -> {
                    walletService.debit(driver.walletId(), new BigDecimal("1.00"), "Pedágio", null);
                    return null;
                });

        assertThat(results.stream().filter(r -> r == null).count()).isEqualTo(10);
        assertThat(results.stream().filter(r -> r == ErrorCode.INSUFFICIENT_BALANCE).count()).isEqualTo(15);
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("0.00");

        BigDecimal ledgerSum = jdbc.queryForObject(
                "SELECT COALESCE(SUM(CASE type WHEN 'CREDIT' THEN amount ELSE -amount END), 0) "
                        + "FROM wallet_transactions WHERE wallet_id = ?", BigDecimal.class, driver.walletId());
        assertThat(ledgerSum).isEqualByComparingTo(balanceOf(driver.walletId()));
    }

    @Test
    void concurrentTopUpsAreAllRecordedWithoutLostUpdates() throws Exception {
        Driver driver = newDriver();

        List<ErrorCode> results = runConcurrently(10,
                () -> {
                    walletService.topUp(userIdOf(driver.email()), new BigDecimal("10.00"));
                    return null;
                });

        assertThat(results).containsOnlyNulls();
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("100.00");
    }

    @Test
    void ledgerRowsCannotBeUpdatedOrDeletedAndInvalidRowsAreRejectedByTheDatabase() throws Exception {
        Driver driver = newDriver();
        topUp(driver, "10.00");

        assertThatThrownBy(() -> jdbc.update("UPDATE wallet_transactions SET description = 'tampered' "
                + "WHERE wallet_id = ?", driver.walletId())).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM wallet_transactions WHERE wallet_id = ?",
                driver.walletId())).isInstanceOf(DataAccessException.class);
        // balance_after that does not match the arithmetic is refused by the CHECK constraint
        assertThatThrownBy(() -> jdbc.update("INSERT INTO wallet_transactions "
                + "(wallet_id, type, amount, balance_before, balance_after, description, created_at) "
                + "VALUES (?, 'CREDIT', 5.00, 10.00, 99.00, 'fake', NOW(6))", driver.walletId()))
                .isInstanceOf(DataAccessException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wallet_transactions WHERE wallet_id = ?",
                Integer.class, driver.walletId())).isEqualTo(1);
    }

    @Test
    void databaseRefusesANegativeWalletBalance() throws Exception {
        Driver driver = newDriver();

        assertThatThrownBy(() -> jdbc.update("UPDATE wallets SET balance = -1.00 WHERE id = ?", driver.walletId()))
                .isInstanceOf(DataAccessException.class);
    }

    private long userIdOf(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
