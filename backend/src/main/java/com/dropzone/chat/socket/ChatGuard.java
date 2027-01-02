package com.dropzone.chat.socket;

import com.dropzone.chat.service.MessageTransactions;
import com.dropzone.security.SocketIdentity;
import com.dropzone.session.repository.AnonymousSessionRepository;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Component
public class ChatGuard implements ChannelInterceptor {
    private final ChatConnections connections;
    private final MessageTransactions messages;
    private final AnonymousSessionRepository sessions;

    public ChatGuard(ChatConnections connections, MessageTransactions messages,
                     AnonymousSessionRepository sessions) {
        this.connections = connections;
        this.messages = messages;
        this.sessions = sessions;
    }

    @Override
    public Message<?> preSend(Message<?> frame, MessageChannel channel) {
        try {
            var headers = MessageHeaderAccessor.getAccessor(frame, StompHeaderAccessor.class);
            if (headers == null) throw new IllegalStateException();
            if (headers.getMessageType() == SimpMessageType.HEARTBEAT) return frame;
            String socket = headers.getSessionId();
            if (socket == null) throw new IllegalStateException();
            switch (headers.getCommand()) {
                case CONNECT, STOMP -> {
                    allow(headers, Set.of("accept-version", "host", "heart-beat", "X-CSRF-TOKEN"));
                    if (!(headers.getUser() instanceof Authentication auth)
                            || !(auth.getPrincipal() instanceof SocketIdentity identity)
                            || !identity.accepts(headers.getFirstNativeHeader("X-CSRF-TOKEN"))) {
                        throw new IllegalStateException();
                    }
                    sessions.findById(identity.session()).orElseThrow().requireValid(Instant.now());
                    connections.connect(socket, identity.session());
                }
                case SUBSCRIBE -> {
                    allow(headers, Set.of("id", "destination", "ack"));
                    String id = subscriptionId(headers);
                    UUID session = connections.session(socket);
                    String destination = headers.getDestination();
                    if ("/user/queue/results".equals(destination)) {
                        sessions.findById(session).orElseThrow().requireValid(Instant.now());
                        connections.results(socket, id);
                    } else {
                        String[] parts = destination.split("/", -1);
                        if (parts.length != 5) throw new IllegalStateException();
                        UUID room = UUID.fromString(parts[3]);
                        if (!ChatConnections.topic(room).equals(destination)) throw new IllegalStateException();
                        connections.subscribe(socket, id, messages.authorize(room, session));
                    }
                }
                case SEND -> {
                    allow(headers, Set.of("destination", "content-type", "content-length"));
                    var scope = connections.member(socket);
                    if (!("/app/rooms/" + scope.roomId() + "/messages").equals(headers.getDestination())) {
                        throw new IllegalStateException();
                    }
                    messages.check(scope);
                }
                case UNSUBSCRIBE -> connections.unsubscribe(socket, subscriptionId(headers));
                case DISCONNECT -> connections.unsubscribe(socket, null);
                default -> throw new IllegalStateException();
            }
            return frame;
        } catch (RuntimeException denied) {
            throw new IllegalStateException("Frame refused");
        }
    }

    private static String subscriptionId(StompHeaderAccessor headers) {
        String id = headers.getSubscriptionId();
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalStateException();
        return id;
    }

    private static void allow(StompHeaderAccessor headers, Set<String> allowed) {
        for (var header : headers.toNativeHeaderMap().entrySet()) {
            if (!allowed.contains(header.getKey()) || header.getValue().size() != 1) {
                throw new IllegalStateException();
            }
        }
    }

    // Run on the outbound executor, after queueing, including private command results.
    public ExecutorChannelInterceptor outbound() {
        return new ExecutorChannelInterceptor() {
            @Override
            public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
                var headers = message.getHeaders();
                if (SimpMessageHeaderAccessor.getMessageType(headers) != SimpMessageType.MESSAGE) return message;
                String socket = SimpMessageHeaderAccessor.getSessionId(headers);
                try {
                    var scope = connections.member(socket);
                    String destination = SimpMessageHeaderAccessor.getDestination(headers);
                    if (!ChatConnections.topic(scope.roomId()).equals(destination)
                            && !destination.startsWith("/queue/results-user")) return null;
                    messages.check(scope);
                    return message;
                } catch (RuntimeException denied) {
                    return null;
                }
            }
        };
    }
}
