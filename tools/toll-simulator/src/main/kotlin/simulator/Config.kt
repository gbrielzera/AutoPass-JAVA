package simulator

import java.math.BigDecimal

enum class Protocol { REST, GRPC, MIXED }

data class Config(
    val baseUrl: String = "http://localhost:8080",
    val grpcTarget: String = "localhost:9090",
    val protocol: Protocol = Protocol.REST,
    /** With admin credentials the simulator provisions its own partner, driver, vehicle and tag. */
    val adminEmail: String? = null,
    val adminPassword: String? = null,
    /** Without them, an existing partner and tag are used. */
    val clientId: String? = null,
    val clientSecret: String? = null,
    val tagCode: String? = null,
    val passages: Int = 40,
    val concurrency: Int = 16,
    val amount: BigDecimal = BigDecimal("7.50"),
    val initialBalance: BigDecimal = BigDecimal("100.00"),
    /** Share of passages that are also sent a second time, at the same moment, with the same key. */
    val duplicateRate: Double = 0.25,
) {
    val bootstrap: Boolean get() = adminEmail != null && adminPassword != null

    fun validate() {
        require(passages > 0) { "--passages must be positive" }
        require(concurrency > 0) { "--concurrency must be positive" }
        require(amount.signum() > 0 && amount.scale() <= 2) { "--amount must be positive with at most 2 decimals" }
        require(initialBalance.signum() > 0 && initialBalance <= BigDecimal("5000.00")) {
            "--initial-balance must be between 0.01 and 5000.00 (single top-up limit)"
        }
        require(duplicateRate in 0.0..1.0) { "--duplicate-rate must be between 0 and 1" }
        require(bootstrap || (clientId != null && clientSecret != null && tagCode != null)) {
            "give either --admin-email/--admin-password (the simulator provisions everything) " +
                "or --client-id/--client-secret/--tag"
        }
    }

    companion object {
        val USAGE = """
            AutoPass toll simulator: many toll booths charging at once.

              --base-url URL          REST base URL            (default http://localhost:8080)
              --grpc HOST:PORT        gRPC target              (default localhost:9090)
              --protocol P            rest | grpc | mixed      (default rest)
              --passages N            number of vehicle passages to charge  (default 40)
              --concurrency N         simultaneous in-flight charges        (default 16)
              --amount X              amount per passage                    (default 7.50)
              --duplicate-rate R      0..1, passages sent twice at once with the same key (default 0.25)

            Self-provisioning (admin creates a partner; a driver with a tag and balance is registered):
              --admin-email E --admin-password P [--initial-balance X]      (default 100.00)

            Existing data instead:
              --client-id ID --client-secret S --tag CODE
        """.trimIndent()

        fun parse(args: Array<String>): Config {
            val values = mutableMapOf<String, String>()
            var i = 0
            while (i < args.size) {
                val flag = args[i]
                require(flag.startsWith("--")) { "unexpected argument '$flag'" }
                require(i + 1 < args.size) { "missing value for $flag" }
                values[flag.removePrefix("--")] = args[i + 1]
                i += 2
            }
            val known = setOf(
                "base-url", "grpc", "protocol", "admin-email", "admin-password", "client-id", "client-secret",
                "tag", "passages", "concurrency", "amount", "initial-balance", "duplicate-rate",
            )
            (values.keys - known).firstOrNull()?.let { throw IllegalArgumentException("unknown option --$it") }
            val d = Config()
            return Config(
                baseUrl = values["base-url"]?.trimEnd('/') ?: d.baseUrl,
                grpcTarget = values["grpc"] ?: d.grpcTarget,
                protocol = values["protocol"]?.let { Protocol.valueOf(it.uppercase()) } ?: d.protocol,
                adminEmail = values["admin-email"],
                adminPassword = values["admin-password"],
                clientId = values["client-id"],
                clientSecret = values["client-secret"],
                tagCode = values["tag"],
                passages = values["passages"]?.toInt() ?: d.passages,
                concurrency = values["concurrency"]?.toInt() ?: d.concurrency,
                amount = values["amount"]?.let(::BigDecimal) ?: d.amount,
                initialBalance = values["initial-balance"]?.let(::BigDecimal) ?: d.initialBalance,
                duplicateRate = values["duplicate-rate"]?.toDouble() ?: d.duplicateRate,
            ).also { it.validate() }
        }
    }
}
