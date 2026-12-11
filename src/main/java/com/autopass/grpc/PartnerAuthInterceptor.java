package com.autopass.grpc;

import com.autopass.security.TokenService;
import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.util.Arrays;

/**
 * Authenticates a gRPC call with the same partner access token the REST API accepts. It uses the
 * same {@link JwtDecoder}, so revoked credentials and deactivated partners are refused here too.
 */
public class PartnerAuthInterceptor implements ServerInterceptor {

    static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    static final String CHARGE_SCOPE = "charges:write";

    /** The authenticated partner id, available to the service while a call is being handled. */
    static final Context.Key<Long> PARTNER_ID = Context.key("partnerId");

    private final JwtDecoder decoder;

    public PartnerAuthInterceptor(JwtDecoder decoder) {
        this.decoder = decoder;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call, Metadata headers,
                                                                 ServerCallHandler<ReqT, RespT> next) {
        String header = headers.get(AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return reject(call, Status.UNAUTHENTICATED.withDescription("Missing bearer token."));
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(header.substring(7).trim());
        } catch (JwtException e) {
            return reject(call, Status.UNAUTHENTICATED.withDescription("Invalid or expired token."));
        }
        if (!"PARTNER".equals(jwt.getClaimAsString(TokenService.ROLE_CLAIM))
                || !hasScope(jwt.getClaimAsString("scope"), CHARGE_SCOPE)) {
            return reject(call, Status.PERMISSION_DENIED.withDescription("A partner token with scope "
                    + CHARGE_SCOPE + " is required."));
        }
        Context context = Context.current().withValue(PARTNER_ID, Long.valueOf(jwt.getSubject()));
        return Contexts.interceptCall(context, call, headers, next);
    }

    private static boolean hasScope(String scopes, String wanted) {
        return scopes != null && Arrays.asList(scopes.split(" ")).contains(wanted);
    }

    private static <ReqT, RespT> ServerCall.Listener<ReqT> reject(ServerCall<ReqT, RespT> call, Status status) {
        call.close(status, new Metadata());
        return new ServerCall.Listener<>() {
        };
    }
}
