package simulator

import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.system.exitProcess
import kotlin.system.measureTimeMillis

fun main(args: Array<String>) {
    if (args.any { it == "--help" || it == "-h" }) {
        println(Config.USAGE)
        return
    }
    val config = try {
        Config.parse(args)
    } catch (e: IllegalArgumentException) {
        System.err.println("error: ${e.message}\n")
        System.err.println(Config.USAGE)
        exitProcess(2)
    }
    exitProcess(runBlocking { execute(config) })
}

/** Returns the process exit code: 0 when every invariant held, 1 otherwise. */
suspend fun execute(config: Config): Int {
    val api = ApiClient(config.baseUrl)
    val runId = UUID.randomUUID().toString().take(8)

    val scenario = if (config.bootstrap) {
        println("Provisioning a partner and a driver (balance ${config.initialBalance}) ...")
        Provisioner.provision(api, config)
    } else {
        Scenario(config.clientId!!, config.clientSecret!!, config.tagCode!!, driverToken = null, initialBalance = null)
    }
    val partnerToken = Provisioner.partnerToken(api, scenario.clientId, scenario.clientSecret)

    val clients = buildList {
        if (config.protocol != Protocol.GRPC) add(RestChargeClient(api, partnerToken))
        if (config.protocol != Protocol.REST) add(GrpcChargeClient(config.grpcTarget, partnerToken))
    }
    println(
        "Charging ${config.amount} x ${config.passages} passages on tag ${scenario.tagCode} " +
            "via ${clients.joinToString("+") { it.name }}, ${config.concurrency} at a time, " +
            "${"%.0f".format(config.duplicateRate * 100)}% sent twice at once ...",
    )

    val results = try {
        var collected = emptyList<PassageResult>()
        val elapsed = measureTimeMillis { collected = Simulation.run(clients, config, scenario.tagCode, runId) }
        println("Done in $elapsed ms (${"%.0f".format(config.passages * 1000.0 / elapsed.coerceAtLeast(1))} passages/s)\n")
        collected
    } finally {
        clients.forEach { it.close() }
    }

    val summary = Simulation.summarize(results)
    printSummary(summary)

    val problems = summary.violations.toMutableList()
    if (summary.failed > 0) problems += "${summary.failed} passages failed (transport/protocol errors)"
    if (scenario.driverToken != null && scenario.initialBalance != null) {
        val balance = api.get("/api/v1/wallet", scenario.driverToken).expect(200, "wallet lookup")["balance"].decimalValue()
        println("Driver wallet: started with ${scenario.initialBalance}, now $balance")
        problems += Simulation.checkMoney(summary, config.amount, scenario.initialBalance, balance)
    } else {
        println("(no driver audit: pass --admin-email/--admin-password to let the simulator check the wallet)")
    }

    println()
    return if (problems.isEmpty()) {
        println("RESULT: PASS - no double charge, no overdraft, answers consistent per idempotency key")
        0
    } else {
        problems.forEach { println("VIOLATION: $it") }
        println("RESULT: FAIL")
        1
    }
}

private fun printSummary(s: Summary) {
    println("Passages:   ${s.passages} (${s.calls} calls, ${s.duplicatePassages} sent twice, ${s.replayedResponses} replayed answers)")
    println("Approved:   ${s.approved}")
    println("Rejected:   ${s.rejected}")
    println("Failed:     ${s.failed}")
    println("By client:  ${s.byClient}")
    println("Latency:    p50 ${"%.1f".format(s.p50Ms)} ms, p95 ${"%.1f".format(s.p95Ms)} ms, p99 ${"%.1f".format(s.p99Ms)} ms")
}
