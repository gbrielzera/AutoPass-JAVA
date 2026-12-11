package simulator

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A tiny in-memory "wallet" behind the ChargeClient interface, to test the simulator's own logic. */
private class FakeClient(
    private var balance: BigDecimal,
    private val allowDoubleCharge: Boolean = false,
) : ChargeClient {
    override val name = "fake"
    private val ids = AtomicLong()
    private val answers = ConcurrentHashMap<String, Outcome>()
    private val lock = Any()
    val currentBalance: BigDecimal get() = synchronized(lock) { balance }

    override suspend fun charge(key: String, tagCode: String, amount: BigDecimal, reference: String): Outcome {
        delay(2)
        synchronized(lock) {
            answers[key]?.let { return replay(it) }
            val outcome = if (balance >= amount) {
                balance -= amount
                Outcome.Approved(ids.incrementAndGet(), replayed = false)
            } else {
                Outcome.Rejected(ids.incrementAndGet(), "INSUFFICIENT_BALANCE", replayed = false)
            }
            if (!allowDoubleCharge) answers[key] = outcome
            return outcome
        }
    }

    private fun replay(o: Outcome): Outcome = when (o) {
        is Outcome.Approved -> o.copy(replayed = true)
        is Outcome.Rejected -> o.copy(replayed = true)
        is Outcome.Failed -> o
    }

    override fun close() = Unit
}

class SimulationTest {

    private val config = Config(
        adminEmail = "a", adminPassword = "b", passages = 40, concurrency = 16,
        amount = BigDecimal("7.50"), initialBalance = BigDecimal("100.00"), duplicateRate = 0.5,
    )

    @Test
    fun `a correct backend passes every invariant`() = runBlocking {
        val fake = FakeClient(config.initialBalance)
        val results = Simulation.run(listOf(fake), config, "TAG-1", "t1")
        val summary = Simulation.summarize(results)

        assertEquals(13, summary.approved)   // floor(100 / 7.50)
        assertEquals(27, summary.rejected)
        assertEquals(0, summary.failed)
        assertTrue(summary.duplicatePassages > 0)
        assertTrue(summary.violations.isEmpty(), summary.violations.toString())
        assertTrue(Simulation.checkMoney(summary, config.amount, config.initialBalance, fake.currentBalance).isEmpty())
    }

    @Test
    fun `a backend that charges retries twice is caught`() = runBlocking {
        val fake = FakeClient(config.initialBalance, allowDoubleCharge = true)
        val results = Simulation.run(listOf(fake), config.copy(duplicateRate = 1.0, passages = 10), "TAG-1", "t2")
        val summary = Simulation.summarize(results)

        assertTrue(summary.violations.isNotEmpty(), "duplicate calls must be flagged")
    }

    @Test
    fun `money check flags a balance that approvals do not explain`() {
        val summary = Simulation.summarize(emptyList()).copy(passages = 40, approved = 13)
        val problems = Simulation.checkMoney(summary, BigDecimal("7.50"), BigDecimal("100.00"), BigDecimal("2.50") + BigDecimal("7.50"))
        assertTrue(problems.any { "final balance" in it })
    }

    @Test
    fun `transport failures are reported separately`() {
        val failed = PassageResult(1, "fake", listOf(Outcome.Failed("boom")), listOf(1.0))
        val summary = Simulation.summarize(listOf(failed))
        assertEquals(1, summary.failed)
        assertEquals(0, summary.approved)
    }

    @Test
    fun `options are parsed and validated`() {
        val parsed = Config.parse(arrayOf("--admin-email", "a@b.c", "--admin-password", "x", "--protocol", "mixed", "--passages", "5"))
        assertEquals(Protocol.MIXED, parsed.protocol)
        assertEquals(5, parsed.passages)
        assertTrue(runCatching { Config.parse(arrayOf("--passages", "5")) }.isFailure)   // no credentials at all
        assertTrue(runCatching { Config.parse(arrayOf("--nope", "1")) }.isFailure)
    }
}
