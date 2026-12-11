package com.autopass.grpc;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.grpc.v1.ChargeServiceGrpc;
import com.autopass.grpc.v1.ChargeStatus;
import com.autopass.grpc.v1.CreateChargeRequest;
import com.autopass.grpc.v1.CreateChargeResponse;
import com.autopass.modules.transaction.dto.ChargeRequest;
import com.autopass.modules.transaction.dto.ChargeResult;
import com.autopass.modules.transaction.dto.TransactionResponse;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.service.ChargeService;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * gRPC adapter over the exact same {@link ChargeService} the REST controller uses: translation of
 * the wire format, validation and error mapping live here; every business rule stays in the domain.
 */
@Component
public class ChargeGrpcService extends ChargeServiceGrpc.ChargeServiceImplBase {

    static final Metadata.Key<String> IDEMPOTENCY_KEY =
            Metadata.Key.of("idempotency-key", Metadata.ASCII_STRING_MARSHALLER);

    private static final Logger log = LoggerFactory.getLogger(ChargeGrpcService.class);

    private final ChargeService chargeService;
    private final Validator validator;

    public ChargeGrpcService(ChargeService chargeService, Validator validator) {
        this.chargeService = chargeService;
        this.validator = validator;
    }

    /**
     * The idempotency key is call metadata, so the gRPC runtime hands it to the method through the
     * interceptor chain; see {@link IdempotencyKeyInterceptor}.
     */
    @Override
    public void createCharge(CreateChargeRequest request, StreamObserver<CreateChargeResponse> observer) {
        try {
            ChargeRequest charge = toDomain(request);
            ChargeResult result = chargeService.charge(PartnerAuthInterceptor.PARTNER_ID.get(),
                    IdempotencyKeyInterceptor.KEY.get(), charge);
            observer.onNext(toGrpc(result));
            observer.onCompleted();
        } catch (BusinessException e) {
            observer.onError(toStatus(e).asRuntimeException());
        } catch (RuntimeException e) {
            log.error("Unexpected error in gRPC CreateCharge", e);
            observer.onError(Status.INTERNAL.withDescription("Internal error.").asRuntimeException());
        }
    }

    private ChargeRequest toDomain(CreateChargeRequest request) {
        BigDecimal amount;
        try {
            amount = request.getAmount().isBlank() ? null : new BigDecimal(request.getAmount().trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "amount must be a decimal number.");
        }
        ChargeRequest charge = new ChargeRequest(request.getTagCode(), amount,
                request.getDescription().isEmpty() ? null : request.getDescription(), request.getExternalReference());
        Set<ConstraintViolation<ChargeRequest>> violations = validator.validate(charge);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted().collect(Collectors.joining("; "));
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, details);
        }
        return charge;
    }

    private static CreateChargeResponse toGrpc(ChargeResult result) {
        TransactionResponse t = result.transaction();
        CreateChargeResponse.Builder response = CreateChargeResponse.newBuilder()
                .setTransactionId(t.id())
                .setStatus(t.status() == TransactionStatus.APPROVED ? ChargeStatus.APPROVED : ChargeStatus.REJECTED)
                .setAmount(t.amount().toPlainString())
                .setTagCode(t.tagCode())
                .setExternalReference(t.externalReference())
                .setReplayed(result.replayed());
        if (t.rejectionReason() != null) {
            response.setRejectionReason(t.rejectionReason().name()).setMessage(t.message());
        }
        if (t.processedAt() != null) {
            response.setProcessedAt(t.processedAt().toString());
        }
        return response.build();
    }

    /** Same codes as the REST API, expressed as gRPC status codes. */
    static Status toStatus(BusinessException e) {
        Status status = switch (e.getCode()) {
            case VALIDATION_ERROR, MALFORMED_REQUEST -> Status.INVALID_ARGUMENT;
            case INVALID_CLIENT, UNAUTHORIZED -> Status.UNAUTHENTICATED;
            case PARTNER_INACTIVE, FORBIDDEN -> Status.PERMISSION_DENIED;
            case DUPLICATE_REFERENCE -> Status.ALREADY_EXISTS;
            case IDEMPOTENCY_KEY_REUSED -> Status.FAILED_PRECONDITION;
            default -> Status.INTERNAL;
        };
        return status.withDescription(e.getCode().name() + ": " + e.getMessage());
    }
}
