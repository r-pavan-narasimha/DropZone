package com.dropzone.chat.controller;

import com.dropzone.chat.dto.ChatApi.*;
import com.dropzone.chat.service.MessageTransactions;
import com.dropzone.chat.socket.ChatConnections;
import com.dropzone.security.RequestLimits;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.messaging.Message;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Controller
public class ChatController {
    private final ChatConnections sockets;
    private final MessageTransactions messages;
    private final SimpMessagingTemplate broker;
    private final RequestLimits limits;
    private final ObjectMapper json;

    public ChatController(ChatConnections sockets, MessageTransactions messages,
                          SimpMessagingTemplate broker, RequestLimits limits, ObjectMapper json) {
        this.sockets = sockets;
        this.messages = messages;
        this.broker = broker;
        this.limits = limits;
        this.json = json;
    }

    @MessageMapping("/rooms/{roomId}/messages")
    @SendToUser(value = "/queue/results", broadcast = false)
    public Event send(Message<byte[]> frame) {
        String socket = SimpMessageHeaderAccessor.getSessionId(frame.getHeaders());
        try {
            var scope = sockets.member(socket);
            UUID room = scope.roomId();
            if (!("/app/rooms/" + room + "/messages").equals(
                    SimpMessageHeaderAccessor.getDestination(frame.getHeaders()))) return null;
            JsonNode input = json.readTree(frame.getPayload());
            String key = input.path("clientMessageId").asText("");
            UUID id = UUID.fromString(key);
            if (!id.toString().equalsIgnoreCase(key)) return null;

            String membership = scope.membershipId().toString();
            int wait = limits.retryAfter(RequestLimits.Action.CHAT_MEMBER, membership, scope.sessionId());
            if (wait == 0) wait = limits.retryAfter(RequestLimits.Action.CHAT_SESSION, membership, scope.sessionId());
            if (wait > 0) return rejected(room, id, "RATE_LIMITED", wait);
            String text = input.path("text").textValue();
            if (input.size() != 2 || text == null || text.isBlank()
                    || text.codePointCount(0, text.length()) > 2000
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
                return rejected(room, id, "VALIDATION_FAILED", null);
            }

            Stored result;
            try {
                // The transactional service commits before returning to this non-transactional handler.
                result = messages.store(scope, id, text);
            } catch (IllegalArgumentException conflict) {
                return rejected(room, id, "KEY_CONFLICT", null);
            } catch (RuntimeException unavailable) {
                return rejected(room, id, "TEMPORARILY_UNAVAILABLE", null);
            }
            var message = result.message();
            if (result.created()) {
                broker.convertAndSend(ChatConnections.topic(room),
                        new Event("MESSAGE_CREATED", room, message.createdAt(), message));
            }
            return new Event("MESSAGE_ACCEPTED", room, Instant.now(),
                    new Accepted(id, message.messageId(), message.seq()));
        } catch (IOException | RuntimeException invalid) {
            // No trusted correlation ID or no remaining subscription. Never echo a raw frame.
            return null;
        }
    }

    private Event rejected(UUID room, UUID id, String code, Integer delay) {
        return new Event("MESSAGE_REJECTED", room, Instant.now(), new Rejected(id, code, delay));
    }
}
