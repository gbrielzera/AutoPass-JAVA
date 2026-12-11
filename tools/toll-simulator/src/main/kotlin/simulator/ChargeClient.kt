package simulator

import com.autopass.grpc.v1.ChargeServiceGrpc
import com.autopass.grpc.v1.ChargeStatus
import com.autopass.grpc.v1.CreateChargeRequest
import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.StatusRuntimeException
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder
import io.grpc.stub.MetadataUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/** What a partner learns from one charge call. */
sealed interface Outcome {
    data class Approved(val transactionId: Long, val replayed: Boolean) : Outcome
    data class Rejected(val transactionId: Long, val reason: String, val replayed: Boolean) : Outcome
    data class Failed(val detail: String) : Outcome
}

interface ChargeClient : AutoCloseable {
    val name: String
    suspend fun charge(key: String, tagCode: String, amount: BigDecimal, reference: String): Outcome
}

class RestChargeClient(private val api: ApiClient, private val token: String) : ChargeClient {
    override val name = "REST"

    override suspend fun charge(key: String, tagCode: String, amount: BigDecimal, reference: String): Outcome {
        val response = try {
            api.postJson(
                "/api/v1/transactions",
                mapOf("tagCode" to tagCode, "amount" to amount, "description" to "Simulated passage", "externalReference" to reference),
                token,
                mapOf("Idempotency-Key" to key),
            )
        } catch (e: Exception) {
            return Outcome.Failed("transport error: ${e.message ?: e.javaClass.simpleName}")
        }
        val body = response.body
        val replayed = response.header("Idempotent-Replayed") == "true"
        return when {
            response.status == 201 && body != null -> Outcome.Approved(body["id"].asLong(), replayed)
            // a refusal is a recorded transaction (HTTP 422 whose body is the transaction)
            response.status == 422 && body?.get("status")?.asText() == "REJECTED" ->
                Outcome.Rejected(body["id"].asLong(), body["rejectionReason"].asText(), replayed)
            else -> Outcome.Failed("HTTP ${response.status} ${body?.get("error")?.asText() ?: ""}".trim())
        }
    }

    override fun close() = Unit
}

class GrpcChargeClient(target: String, private val token: String) : ChargeClient {
    override val name = "gRPC"

    private val channel: ManagedChannel = NettyChannelBuilder.forTarget(target).usePlaintext().build()
    private val authorization = Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER)
    private val idempotencyKey = Metadata.Key.of("idempotency-key", Metadata.ASCII_STRING_MARSHALLER)

    override suspend fun charge(key: String, tagCode: String, amount: BigDecimal, reference: String): Outcome {
        val metadata = Metadata().apply {
            put(authorization, "Bearer $token")
            put(idempotencyKey, key)
        }
        val stub = ChargeServiceGrpc.newBlockingStub(channel)
            .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata))
        val request = CreateChargeRequest.newBuilder()
            .setTagCode(tagCode).setAmount(amount.toPlainString())
            .setDescription("Simulated passage").setExternalReference(reference).build()
        return try {
            val response = withContext(Dispatchers.IO) { stub.createCharge(request) }
            when (response.status) {
                ChargeStatus.APPROVED -> Outcome.Approved(response.transactionId, response.replayed)
                ChargeStatus.REJECTED ->
                    Outcome.Rejected(response.transactionId, response.rejectionReason, response.replayed)
                else -> Outcome.Failed("unexpected status ${response.status}")
            }
        } catch (e: StatusRuntimeException) {
            Outcome.Failed("gRPC ${e.status.code}")
        }
    }

    override fun close() {
        channel.shutdown().awaitTermination(5, TimeUnit.SECONDS)
    }
}
