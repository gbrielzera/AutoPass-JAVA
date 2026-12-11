package simulator

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.random.Random
import kotlin.system.measureNanoTime

/** Everything observed for one vehicle passage: one call, or two simultaneous calls with the same key. */
data class PassageResult(
    val index: Int,
    val client: String,
    val outcomes: List<Outcome>,
    val latenciesMs: List<Double>,
)

data class Summary(
    val passages: Int,
    val calls: Int,
    val approved: Int,
    val rejected: Int,
    val failed: Int,
    val duplicatePassages: Int,
    val replayedResponses: Int,
    val p50Ms: Double,
    val p95Ms: Double,
    val p99Ms: Double,
    val byClient: Map<String, Int>,
    /** Things that must never happen (double charges, inconsistent answers for one key). */
    val violations: List<String>,
)

object Simulation {

    suspend fun run(clients: List<ChargeClient>, config: Config, tagCode: String, runId: String): List<PassageResult> {
        require(clients.isNotEmpty())
        val permits = Semaphore(config.concurrency)
        return coroutineScope {
            (1..config.passages).map { index ->
                async {
                    permits.withPermit {
                        val client = clients[(index - 1) % clients.size]
                        val key = "sim-$runId-$index"
                        val duplicated = Random.nextDouble() < config.duplicateRate
                        passage(index, client, key, tagCode, config, if (duplicated) 2 else 1)
                    }
                }
            }.awaitAll()
        }
    }

    /** Sends the same request {@code copies} times at once: a retry storm that must charge only once. */
    private suspend fun passage(
        index: Int, client: ChargeClient, key: String, tagCode: String, config: Config, copies: Int,
    ): PassageResult = coroutineScope {
        val calls = (1..copies).map {
            async {
                var outcome: Outcome? = null
                val nanos = measureNanoTime { outcome = client.charge(key, tagCode, config.amount, key) }
                outcome!! to nanos / 1_000_000.0
            }
        }.awaitAll()
        PassageResult(index, client.name, calls.map { it.first }, calls.map { it.second })
    }

    fun summarize(results: List<PassageResult>): Summary {
        val violations = mutableListOf<String>()
        var approved = 0
        var rejected = 0
        var failed = 0
        var replayed = 0
        for (passage in results) {
            replayed += passage.outcomes.count { it is Outcome.Approved && it.replayed || it is Outcome.Rejected && it.replayed }
            val decided = passage.outcomes.filter { it !is Outcome.Failed }
            if (decided.size < passage.outcomes.size) {
                failed++
                continue
            }
            val ids = decided.map { if (it is Outcome.Approved) it.transactionId else (it as Outcome.Rejected).transactionId }
            val kinds = decided.map { it::class }.distinct()
            if (ids.distinct().size > 1 || kinds.size > 1) {
                violations += "passage ${passage.index}: same idempotency key got different answers $decided"
            }
            val fresh = decided.count { it is Outcome.Approved && !it.replayed || it is Outcome.Rejected && !it.replayed }
            if (fresh != 1) {
                violations += "passage ${passage.index}: $fresh responses claimed to be the original (expected exactly 1)"
            }
            if (decided.first() is Outcome.Approved) approved++ else rejected++
        }
        val latencies = results.flatMap { it.latenciesMs }.sorted()
        return Summary(
            passages = results.size,
            calls = results.sumOf { it.outcomes.size },
            approved = approved,
            rejected = rejected,
            failed = failed,
            duplicatePassages = results.count { it.outcomes.size > 1 },
            replayedResponses = replayed,
            p50Ms = percentile(latencies, 50.0),
            p95Ms = percentile(latencies, 95.0),
            p99Ms = percentile(latencies, 99.0),
            byClient = results.groupingBy { it.client }.eachCount(),
            violations = violations,
        )
    }

    /**
     * Money invariants for a driver that started with [initialBalance] and was only charged [amount]
     * per passage: never overdrawn, exactly as many approvals as the balance allows, and a final
     * balance equal to what the approvals explain.
     */
    fun checkMoney(
        summary: Summary, amount: BigDecimal, initialBalance: BigDecimal, finalBalance: BigDecimal,
    ): List<String> {
        val problems = mutableListOf<String>()
        val expectedBalance = initialBalance - amount.multiply(BigDecimal(summary.approved))
        if (finalBalance.compareTo(expectedBalance) != 0) {
            problems += "final balance $finalBalance, but ${summary.approved} approvals of $amount from $initialBalance imply $expectedBalance"
        }
        if (finalBalance.signum() < 0) {
            problems += "wallet overdrawn: $finalBalance"
        }
        if (summary.failed == 0) {
            val affordable = initialBalance.divide(amount, 0, RoundingMode.FLOOR).toInt()
            val expectedApproved = minOf(summary.passages, affordable)
            if (summary.approved != expectedApproved) {
                problems += "expected exactly $expectedApproved approvals ($affordable affordable, ${summary.passages} passages), got ${summary.approved}"
            }
        }
        return problems
    }

    private fun percentile(sorted: List<Double>, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val rank = Math.ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }
}
