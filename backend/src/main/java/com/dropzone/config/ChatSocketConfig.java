package com.dropzone.config;

import com.dropzone.chat.socket.ChatGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
public class ChatSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final ChatGuard guard;
    private final ObjectMapper json;
    private final String origin;
    private final ThreadPoolTaskScheduler heartbeats = new ThreadPoolTaskScheduler();

    public ChatSocketConfig(ChatGuard guard, ObjectMapper json, @Value("${dropzone.origin}") String origin) {
        this.guard = guard;
        this.json = json;
        this.origin = origin;
    }

    @Override
    public boolean configureMessageConverters(List<MessageConverter> converters) {
        // Share Boot's UTC timestamp format with REST history.
        var converter = new MappingJackson2MessageConverter();
        converter.setObjectMapper(json);
        converters.add(converter);
        return true;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOrigins(origin);
        registry.setPreserveReceiveOrder(true);
        registry.setErrorHandler(new StompSubProtocolErrorHandler() {
            @Override
            public Message<byte[]> handleClientMessageProcessingError(Message<byte[]> message, Throwable error) {
                var headers = StompHeaderAccessor.create(StompCommand.ERROR);
                headers.setMessage("Request refused");
                return MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
            }
        });
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setApplicationDestinationPrefixes("/app");
        registry.enableSimpleBroker("/topic", "/queue")
                .setTaskScheduler(heartbeats).setHeartbeatValue(new long[]{10_000, 10_000});
    }

    @jakarta.annotation.PostConstruct
    void initialize() {
        heartbeats.setThreadNamePrefix("chat-heartbeat-");
        heartbeats.initialize();
    }

    @jakarta.annotation.PreDestroy
    void shutdown() {
        heartbeats.shutdown();
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setMessageSizeLimit(32 * 1024).setSendBufferSizeLimit(256 * 1024)
                .setSendTimeLimit(10_000).setTimeToFirstMessage(10_000);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(guard);
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(guard.outbound());
    }
}
