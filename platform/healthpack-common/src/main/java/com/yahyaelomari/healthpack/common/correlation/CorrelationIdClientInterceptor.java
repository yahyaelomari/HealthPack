package com.yahyaelomari.healthpack.common.correlation;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import java.util.Locale;

/** Sends the current correlation ID along with every gRPC call. */
class CorrelationIdClientInterceptor implements ClientInterceptor {

    static final Metadata.Key<String> KEY =
            Metadata.Key.of(CorrelationId.HEADER.toLowerCase(Locale.ROOT), Metadata.ASCII_STRING_MARSHALLER);

    @Override
    public <Q, A> ClientCall<Q, A> interceptCall(MethodDescriptor<Q, A> method, CallOptions options, Channel next) {
        return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, options)) {
            @Override
            public void start(Listener<A> listener, Metadata headers) {
                String id = CorrelationId.current();
                if (id != null) {
                    headers.put(KEY, id);
                }
                super.start(listener, headers);
            }
        };
    }
}
