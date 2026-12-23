package com.yahyaelomari.healthpack.chat.config;

import com.yahyaelomari.healthpack.chat.live.FrameCorrelation;
import com.yahyaelomari.healthpack.chat.live.FrameRules;
import com.yahyaelomari.healthpack.chat.live.LiveConnections;
import com.yahyaelomari.healthpack.chat.live.TicketHandshake;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.task.SimpleAsyncTaskSchedulerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.SimpleAsyncTaskScheduler;
import org.springframework.security.messaging.context.SecurityContextChannelInterceptor;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * The live connections: STOMP over a WebSocket, with RabbitMQ in the middle. docs/chat.md shows what goes over them.
 *
 * <p>Spring Security's own switch for this, {@code @EnableWebSocketSecurity}, isn't used: it insists on a CSRF token,
 * and here the ticket already proves that the request comes from the web app.
 */
@Configuration
@EnableWebSocketMessageBroker
@EnableConfigurationProperties(StompRelay.class)
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    static final String ENDPOINT = "/ws/chat";

    /** Room for the longest message, 4000 characters, in any script. */
    private static final int LARGEST_FRAME = 16 * 1024;

    private static final int FIRST_FRAME_WITHIN =
            Math.toIntExact(Duration.ofSeconds(10).toMillis());

    private final TicketHandshake handshake;
    private final LiveConnections connections;
    private final FrameRules rules;
    private final FrameCorrelation correlation;
    private final StompRelay relay;
    private final String[] allowedOrigins;

    public WebSocketConfig(
            TicketHandshake handshake,
            LiveConnections connections,
            FrameRules rules,
            FrameCorrelation correlation,
            StompRelay relay,
            @Value("${healthpack.chat.allowed-origins}") String[] allowedOrigins) {
        this.handshake = handshake;
        this.connections = connections;
        this.rules = rules;
        this.correlation = correlation;
        this.relay = relay;
        this.allowedOrigins = allowedOrigins.clone();
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Otherwise two messages sent right after each other can be saved in the wrong order
        registry.setPreserveReceiveOrder(true);
        registry.addEndpoint(ENDPOINT)
                .setHandshakeHandler(handshake)
                .addInterceptors(handshake)
                .setAllowedOrigins(allowedOrigins);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration
                .setMessageSizeLimit(LARGEST_FRAME)
                .setTimeToFirstMessage(FIRST_FRAME_WITHIN)
                .addDecoratorFactory(connections);
    }

    /** In this order: who it is, whether they may, and only then the work. */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new SecurityContextChannelInterceptor(), rules, correlation);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setPreservePublishOrder(true);
        registry.setApplicationDestinationPrefixes("/app");
        // Topics only: RabbitMQ throws away what nobody listens to, while a "/queue" would stay and fill up
        registry.enableStompBrokerRelay("/topic")
                .setRelayHost(relay.host())
                .setRelayPort(relay.port())
                .setSystemLogin(relay.login())
                .setSystemPasscode(relay.passcode())
                .setClientLogin(relay.login())
                .setClientPasscode(relay.passcode());
    }

    /**
     * For the scheduled jobs. Left to themselves they would run on the few threads that send the heartbeats of the
     * live connections, and hold them up while Kafka or RabbitMQ is slow.
     */
    @Bean
    public SimpleAsyncTaskScheduler taskScheduler(SimpleAsyncTaskSchedulerBuilder builder) {
        return builder.build();
    }
}
