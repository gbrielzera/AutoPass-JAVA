package simulator

import java.math.BigDecimal
import java.util.UUID
import kotlin.random.Random

/** What the simulation needs: partner credentials, a tag to charge and (when known) the driver to audit. */
data class Scenario(
    val clientId: String,
    val clientSecret: String,
    val tagCode: String,
    val driverToken: String?,
    val initialBalance: BigDecimal?,
)

/** Creates a partner (as admin) and a driver with vehicle, tag and balance through the public API. */
object Provisioner {

    suspend fun provision(api: ApiClient, config: Config): Scenario {
        val adminToken = api.postJson(
            "/api/v1/auth/login",
            mapOf("email" to config.adminEmail, "password" to config.adminPassword),
        ).expect(200, "admin login")["accessToken"].asText()

        val partner = api.postJson(
            "/api/v1/partners",
            mapOf("name" to "Simulated Toll Plaza", "document" to TestData.cnpj(), "partnerType" to "TOLL"),
            adminToken,
        ).expect(201, "partner creation")

        val email = "sim-${UUID.randomUUID()}@example.com"
        val password = "sim-" + UUID.randomUUID()
        api.postJson(
            "/api/v1/auth/register",
            mapOf("name" to "Sim Driver", "email" to email, "password" to password, "cpf" to TestData.cpf()),
        ).expect(201, "driver registration")
        val driverToken = api.postJson("/api/v1/auth/login", mapOf("email" to email, "password" to password))
            .expect(200, "driver login")["accessToken"].asText()

        val vehicleId = api.postJson(
            "/api/v1/vehicles",
            mapOf("plate" to TestData.plate(), "model" to "Gol", "brand" to "VW", "color" to "Prata", "vehicleType" to "CAR"),
            driverToken,
        ).expect(201, "vehicle creation")["id"].asLong()

        val tagCode = TestData.tagCode()
        api.postJson("/api/v1/vehicles/$vehicleId/tags", mapOf("code" to tagCode), driverToken)
            .expect(201, "tag association")
        api.postJson("/api/v1/wallet/top-ups", mapOf("amount" to config.initialBalance), driverToken)
            .expect(201, "top-up")

        return Scenario(
            clientId = partner["clientId"].asText(),
            clientSecret = partner["clientSecret"].asText(),
            tagCode = tagCode,
            driverToken = driverToken,
            initialBalance = config.initialBalance,
        )
    }

    suspend fun partnerToken(api: ApiClient, clientId: String, clientSecret: String): String =
        api.postForm(
            "/oauth2/token",
            mapOf("grant_type" to "client_credentials", "client_id" to clientId, "client_secret" to clientSecret),
        ).expect(200, "partner token request")["access_token"].asText()
}

/** Valid, random identifiers (the API validates CPF/CNPJ check digits and plate format). */
object TestData {
    fun cpf(): String {
        val base = digits(9)
        val first = cpfDigit(base, 10)
        return base + first + cpfDigit(base + first, 11)
    }

    fun cnpj(): String {
        val base = digits(8) + "0001"
        val first = cnpjDigit(base, intArrayOf(5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2))
        val second = cnpjDigit(base + first, intArrayOf(6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2))
        return base + first + second
    }

    fun plate(): String =
        "${letter()}${letter()}${letter()}${Random.nextInt(10)}${letter()}${Random.nextInt(10)}${Random.nextInt(10)}"

    fun tagCode(): String = "TAG-" + UUID.randomUUID().toString().take(13).uppercase()

    private fun letter(): Char = 'A' + Random.nextInt(26)

    private fun digits(count: Int): String = (1..count).joinToString("") { Random.nextInt(10).toString() }

    private fun cpfDigit(digits: String, weightStart: Int): Int {
        val sum = digits.indices.sumOf { (digits[it] - '0') * (weightStart - it) }
        val rest = (sum * 10) % 11
        return if (rest == 10) 0 else rest
    }

    private fun cnpjDigit(digits: String, weights: IntArray): Int {
        val sum = digits.indices.sumOf { (digits[it] - '0') * weights[it] }
        val rest = sum % 11
        return if (rest < 2) 0 else 11 - rest
    }
}
