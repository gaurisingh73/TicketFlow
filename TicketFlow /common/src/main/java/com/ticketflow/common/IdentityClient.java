package com.ticketflow.common;

import com.ticketflow.identity.*;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

public final class IdentityClient implements AutoCloseable {
    private final ManagedChannel channel;
    public IdentityClient(String host, int port) {
        channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
    }
    public UUID authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() > 256)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in first");
        try {
            return UUID.fromString(IdentityGrpc.newBlockingStub(channel).withDeadlineAfter(2, TimeUnit.SECONDS)
                    .validate(SessionRequest.newBuilder().setToken(authorization.substring(7)).build()).getUserId());
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.UNAUTHENTICATED)
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session expired or invalid");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Identity service unavailable");
        }
    }
    @Override public void close() { channel.shutdownNow(); }
}
