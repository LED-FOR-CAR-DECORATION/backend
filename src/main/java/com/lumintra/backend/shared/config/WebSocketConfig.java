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

    @Value("${app.cors.allowed-origin-patterns:*}")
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
        String[] patterns = (allowedOriginPatterns == null || allowedOriginPatterns.isBlank())
                ? new String[]{"*"}
                : allowedOriginPatterns.split("\\s*,\\s*");
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(patterns);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompAuthChannelInterceptor);
    }
}