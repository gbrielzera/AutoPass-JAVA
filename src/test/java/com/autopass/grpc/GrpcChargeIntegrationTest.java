package com.autopass.grpc;

import com.autopass.grpc.v1.ChargeServiceGrpc;
import com.autopass.grpc.v1.ChargeStatus;
import com.autopass.grpc.v1.CreateChargeRequest;
import com.autopass.grpc.v1.CreateChargeResponse;
import com.autopass.support.IntegrationTestBase;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.stub.MetadataUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GrpcChargeIntegrationTest extends IntegrationTestBase {

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> IDEMPOTENCY_KEY =
            Metadata.Key.of("idempotency-key", Metadata.ASCII_STRING_MARSHALLER);

    @Autowired GrpcServer grpcServer;
    private ManagedChannel channel;

    @BeforeEach
    void connect() {
        channel = NettyChannelBuilder.forAddress("localhost", grpcServer.getPort()).usePlaintext().build();
    }

    @AfterEach
    void disconnect() throws InterruptedException {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    private ChargeServiceGrpc.ChargeServiceBlockingStub stub(String token, String key) {
        Metadata metadata = new Metadata();
        if (token != null) {
            metadata.put(AUTHORIZATION, "Bearer " + token);
        }
        if (key != null) {
            metadata.put(IDEMPOTENCY_KEY, key);
        }
        return ChargeServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    private static CreateChargeRequest request(String tagCode, String amount, String reference) {
        return CreateChargeRequest.newBuilder().setTagCode(tagCode).setAmount(amount)
                .setDescription("Toll plaza 1").setExternalReference(reference).build();
    }

    private static Status.Code codeOf(Throwable t) {
        return ((StatusRuntimeException) t).getStatus().getCode();
    }

    @Test
    void approvedChargeDebitsTheWalletAndARetryIsAReplay() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();
        CreateChargeRequest request = request(driver.tagCode(), "18.50", uniqueReference());

        CreateChargeResponse first = stub(partner.token(), key).createCharge(request);
        CreateChargeResponse retry = stub(partner.token(), key).createCharge(request);

        assertThat(first.getStatus()).isEqualTo(ChargeStatus.APPROVED);
        assertThat(first.getAmount()).isEqualTo("18.50");
        assertThat(first.getReplayed()).isFalse();
        assertThat(retry.getReplayed()).isTrue();
        assertThat(retry.getTransactionId()).isEqualTo(first.getTransactionId());
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("31.50");
    }

    @Test
    void aBusinessRefusalIsANormalResponseWithTheReason() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("5.00");

        CreateChargeResponse response = stub(partner.token(), uniqueKey())
                .createCharge(request(driver.tagCode(), "18.50", uniqueReference()));

        assertThat(response.getStatus()).isEqualTo(ChargeStatus.REJECTED);
        assertThat(response.getRejectionReason()).isEqualTo("INSUFFICIENT_BALANCE");
        assertThat(response.getMessage()).contains("Saldo insuficiente");
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("5.00");
    }

    @Test
    void sameKeyWithOtherContentAndDuplicateReferencesUseDistinctStatusCodes() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String key = uniqueKey();
        String reference = uniqueReference();
        stub(partner.token(), key).createCharge(request(driver.tagCode(), "10.00", reference));

        assertThatThrownBy(() -> stub(partner.token(), key)
                .createCharge(request(driver.tagCode(), "11.00", reference)))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.FAILED_PRECONDITION));
        assertThatThrownBy(() -> stub(partner.token(), uniqueKey())
                .createCharge(request(driver.tagCode(), "10.00", reference)))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.ALREADY_EXISTS));
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("40.00");
    }

    @Test
    void restAndGrpcShareTheSameBusinessRules() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        String reference = uniqueReference();

        stub(partner.token(), uniqueKey()).createCharge(request(driver.tagCode(), "10.00", reference));

        // the reference approved over gRPC cannot be charged again over REST
        charge(partner.token(), uniqueKey(), driver.tagCode(), "10.00", reference)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DUPLICATE_REFERENCE"));
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("40.00");
    }

    @Test
    void callsWithoutAValidPartnerTokenAreRefused() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");
        CreateChargeRequest request = request(driver.tagCode(), "5.00", uniqueReference());

        assertThatThrownBy(() -> stub(null, uniqueKey()).createCharge(request))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.UNAUTHENTICATED));
        assertThatThrownBy(() -> stub("not-a-jwt", uniqueKey()).createCharge(request))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.UNAUTHENTICATED));
        // a driver's token is valid, but not a partner token
        assertThatThrownBy(() -> stub(driver.token(), uniqueKey()).createCharge(request))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.PERMISSION_DENIED));

        // rotating the credentials revokes the partner's token for gRPC as well
        mockMvc.perform(withToken(post("/api/v1/partners/" + partner.id() + "/credentials"), adminToken()))
                .andExpect(status().isCreated());
        assertThatThrownBy(() -> stub(partner.token(), uniqueKey()).createCharge(request))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.UNAUTHENTICATED));
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("50.00");
    }

    @Test
    void invalidRequestsAreInvalidArguments() throws Exception {
        PartnerAccess partner = newPartner();
        Driver driver = newDriverWithTag("50.00");

        for (String amount : new String[]{"abc", "", "0", "-5", "1.234", "10000.01"}) {
            assertThatThrownBy(() -> stub(partner.token(), uniqueKey())
                    .createCharge(request(driver.tagCode(), amount, uniqueReference())))
                    .as("amount '%s'", amount)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.INVALID_ARGUMENT));
        }
        // no idempotency key, and a malformed one
        assertThatThrownBy(() -> stub(partner.token(), null)
                .createCharge(request(driver.tagCode(), "5.00", uniqueReference())))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.INVALID_ARGUMENT));
        assertThatThrownBy(() -> stub(partner.token(), "short")
                .createCharge(request(driver.tagCode(), "5.00", uniqueReference())))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(Status.Code.INVALID_ARGUMENT));
        assertThat(balanceOf(driver.walletId())).isEqualByComparingTo("50.00");
    }
}
