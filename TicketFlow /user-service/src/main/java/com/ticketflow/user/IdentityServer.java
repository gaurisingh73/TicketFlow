package com.ticketflow.user;

import com.ticketflow.identity.*;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
public class IdentityServer implements SmartLifecycle {
    private final UserService users;
    private final int port;
    private Server server;
    public IdentityServer(UserService users, @Value("${USER_GRPC_PORT:9091}") int port) {
        this.users = users; this.port = port;
    }
    @Override public void start() {
        try {
            server = ServerBuilder.forPort(port).addService(new IdentityGrpc.IdentityImplBase() {
                @Override public void validate(SessionRequest request, StreamObserver<SessionUser> observer) {
                    try {
                        var user = users.validate(request.getToken());
                        if (user.isEmpty()) { observer.onError(Status.UNAUTHENTICATED.asRuntimeException()); return; }
                        observer.onNext(SessionUser.newBuilder().setUserId(user.get().id().toString()).setName(user.get().name()).build());
                        observer.onCompleted();
                    } catch (RuntimeException e) { observer.onError(Status.UNAVAILABLE.asRuntimeException()); }
                }
            }).build().start();
        } catch (IOException e) { throw new IllegalStateException("Cannot start gRPC server",e); }
    }
    @Override public void stop() { if (server != null) server.shutdownNow(); }
    @Override public boolean isRunning() { return server != null && !server.isShutdown(); }
}
