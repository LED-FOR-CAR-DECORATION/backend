package com.lumintra.backend.shared.config;

import com.lumintra.backend.shared.security.StompAuthChannelInterceptor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Stream;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompAuthChannelInterceptor stompAuthChannelInterceptor;

    /**
     * Reuse the scheduler Spring registers for the broker instead of declaring a new TaskScheduler bean: a second
     * TaskScheduler bean would make @Scheduled jobs (SLA, metrics snapshot, payment expiry) lose their scheduler.
     * {@code @Lazy} because that scheduler is created by this same broker configuration.
     */
    private final TaskScheduler messageBrokerTaskScheduler;

    /**
     * Heart-beat (ms) the simple broker sends and expects. Without it a half-open socket (Wi-Fi switch, proxy idle
     * timeout, laptop sleep) stays "connected" on the client and chat messages are silently lost.
     */
    static final long[] HEARTBEAT_MS = {10_000L, 10_000L};

    /** Exact origins allowed for REST (see SecurityConfig); the handshake must accept them too. */
    @Value("${app.cors.allowed-origins:}")
    private String allowedOrigins;

    @Value("${app.cors.allowed-origin-patterns:}")
    private String allowedOriginPatterns;

    public WebSocketConfig(
            StompAuthChannelInterceptor stompAuthChannelInterceptor,
            @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler messageBrokerTaskScheduler) {
        this.stompAuthChannelInterceptor = stompAuthChannelInterceptor;
        this.messageBrokerTaskScheduler = messageBrokerTaskScheduler;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        config.enableSimpleBroker("/topic")
                .setHeartbeatValue(HEARTBEAT_MS)
                .setTaskScheduler(messageBrokerTaskScheduler);
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(resolveAllowedOriginPatterns(allowedOrigins, allowedOriginPatterns));
    }

    /**
     * Origins allowed to open the STOMP handshake: the same exact origins and patterns as REST CORS. Reading only
     * the patterns let localhost through but rejected the deployed site (https://www.lumintra.shop) with 403, so
     * chat never connected there. An exact origin is also a valid origin pattern. Nothing configured keeps the
     * previous default of allowing any origin.
     */
    static String[] resolveAllowedOriginPatterns(String origins, String patterns) {
        String[] merged = Stream.of(origins, patterns)
                .filter(Objects::nonNull)
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .distinct()
                .toArray(String[]::new);
        return merged.length == 0 ? new String[]{"*"} : merged;
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompAuthChannelInterceptor);
    }
}