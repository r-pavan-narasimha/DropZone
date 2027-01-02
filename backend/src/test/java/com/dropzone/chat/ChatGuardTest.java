package com.dropzone.chat;

import com.dropzone.chat.service.MessageTransactions;
import com.dropzone.chat.socket.ChatConnections;
import com.dropzone.chat.socket.ChatGuard;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.session.repository.AnonymousSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.support.MessageBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatGuardTest {
    @SuppressWarnings("unchecked")
    private final ObjectProvider<SimpMessagingTemplate> provider = mock(ObjectProvider.class);
    private final ChatConnections connections = new ChatConnections(provider);
    private final MemberScope actor = new MemberScope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    @Test
    void multipleTabsSharePresenceAndDuplicateDisconnectsAreSafe() {
        var broker = mock(SimpMessagingTemplate.class);
        when(provider.getObject()).thenReturn(broker);
        for (String socket : new String[]{"one", "two"}) {
            connections.connect(socket, actor.sessionId());
            connections.subscribe(socket, "room", actor);
        }
        connections.unsubscribe("one", null);
        connections.unsubscribe("one", null);
        assertThat(connections.online(actor.membershipId())).isTrue();
        connections.unsubscribe("two", null);
        assertThat(connections.online(actor.membershipId())).isFalse();
        verify(broker, times(2)).convertAndSend(eq(ChatConnections.topic(actor.roomId())), any(Object.class));
    }

    @Test
    void queuedDeliveryIsRecheckedAfterRevocation() {
        when(provider.getObject()).thenReturn(mock(SimpMessagingTemplate.class));
        connections.connect("tab", actor.sessionId());
        connections.subscribe("tab", "events", actor);
        var transactions = mock(MessageTransactions.class);
        var guard = new ChatGuard(connections, transactions, mock(AnonymousSessionRepository.class)).outbound();
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setSessionId("tab");
        headers.setDestination(ChatConnections.topic(actor.roomId()));
        var frame = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
        assertThat(guard.beforeHandle(frame, null, null)).isSameAs(frame);
        doThrow(new IllegalStateException()).when(transactions).check(actor);
        assertThat(guard.beforeHandle(frame, null, null)).isNull();
    }
}
