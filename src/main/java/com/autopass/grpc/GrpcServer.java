package com.autopass.grpc;

import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Runs the gRPC server next to the web server, tied to the application lifecycle.
 * Set {@code autopass.grpc.enabled=false} to turn it off; port 0 picks a free port (tests).
 */
@Component
@ConditionalOnProperty(name = "autopass.grpc.enabled", havingValue = "true", matchIfMissing = true)
public class GrpcServer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GrpcServer.class);

    private final ChargeGrpcService chargeService;
    private final JwtDecoder jwtDecoder;
    private final int configuredPort;
    private Server server;

    public GrpcServer(ChargeGrpcService chargeService, JwtDecoder jwtDecoder,
                      @Value("${autopass.grpc.port:9090}") int configuredPort) {
        this.chargeService = chargeService;
        this.jwtDecoder = jwtDecoder;
        this.configuredPort = configuredPort;
    }

    @Override
    public void start() {
        // interceptors added last run first: authenticate, then read the idempotency key.
        var service = ServerInterceptors.intercept(chargeService,
                new IdempotencyKeyInterceptor(), new PartnerAuthInterceptor(jwtDecoder));
        try {
            server = NettyServerBuilder.forPort(configuredPort).addService(service).build().start();
        } catch (IOException e) {
            throw new IllegalStateException("Could not start the gRPC server on port " + configuredPort, e);
        }
        log.info("gRPC server listening on port {}", server.getPort());
    }

    @Override
    public void stop() {
        if (server == null) {
            return;
        }
        server.shutdown();
        try {
            if (!server.awaitTermination(10, TimeUnit.SECONDS)) {
                server.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            server.shutdownNow();
        }
    }

    @Override
    public boolean isRunning() {
        return server != null && !server.isShutdown();
    }

    public int getPort() {
        return server.getPort();
    }
}
