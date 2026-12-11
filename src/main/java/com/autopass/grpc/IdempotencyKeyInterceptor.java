package com.autopass.grpc;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;

/**
 * Exposes the {@code idempotency-key} call metadata to the service method. A missing key is passed
 * on as null and rejected by the charge use case with the same message as the REST API.
 */
public class IdempotencyKeyInterceptor implements ServerInterceptor {

    static final Context.Key<String> KEY = Context.key("idempotencyKey");

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call, Metadata headers,
                                                                 ServerCallHandler<ReqT, RespT> next) {
        Context context = Context.current().withValue(KEY, headers.get(ChargeGrpcService.IDEMPOTENCY_KEY));
        return Contexts.interceptCall(context, call, headers, next);
    }
}
