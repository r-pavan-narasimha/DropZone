package com.dropzone.chat.socket;

import com.dropzone.chat.dto.ChatApi.Event;
import com.dropzone.chat.dto.ChatApi.Presence;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.membership.dto.MembershipChange;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.context.event.EventListener;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class ChatConnections {
    private static final class Connection {
        final UUID session;
        String results;
        String events;
        MemberScope member;

        Connection(UUID session) {
            this.session = session;
        }
    }

    private final Map<String, Connection> sockets = new HashMap<>();
    private final ObjectProvider<SimpMessagingTemplate> broker;

    public ChatConnections(ObjectProvider<SimpMessagingTemplate> broker) {
        this.broker = broker;
    }

    public static String topic(UUID roomId) {
        return "/topic/rooms/" + roomId + "/events";
    }

    public synchronized void connect(String socket, UUID session) {
        long count = sockets.values().stream().filter(c -> c.session.equals(session)).count();
        if (count >= 5 || sockets.containsKey(socket)) throw new IllegalStateException();
        sockets.put(socket, new Connection(session));
    }

    public synchronized UUID session(String socket) {
        Connection c = sockets.get(socket);
        if (c == null) throw new IllegalStateException();
        return c.session;
    }

    public synchronized MemberScope member(String socket) {
        Connection c = sockets.get(socket);
        if (c == null || c.member == null) throw new IllegalStateException();
        return c.member;
    }

    public synchronized boolean online(UUID membership) {
        return sockets.values().stream().anyMatch(c ->
                c.member != null && membership.equals(c.member.membershipId()));
    }

    public synchronized void results(String socket, String id) {
        Connection c = sockets.get(socket);
        if (c == null || c.results != null || id.equals(c.events)) throw new IllegalStateException();
        c.results = id;
    }

    public void subscribe(String socket, String id, MemberScope member) {
        boolean first;
        synchronized (this) {
            Connection c = sockets.get(socket);
            if (c == null || c.events != null || id.equals(c.results)
                    || !member.sessionId().equals(c.session)) throw new IllegalStateException();
            first = !online(member.membershipId());
            c.events = id;
            c.member = member;
        }
        if (first) notify(member.roomId(), new Presence(member.membershipId(), "ONLINE", null));
    }

    public void unsubscribe(String socket, String id) {
        MemberScope last = null;
        synchronized (this) {
            Connection c = sockets.get(socket);
            if (c == null) return;
            if (id == null) sockets.remove(socket);
            else if (id.equals(c.results)) {
                c.results = null;
                return;
            } else if (!id.equals(c.events)) return;
            MemberScope old = c.member;
            // Keep the original subscription ID reserved. A different room needs a fresh socket.
            c.member = null;
            if (old != null && !online(old.membershipId())) last = old;
        }
        if (last != null) notify(last.roomId(), new Presence(last.membershipId(), "OFFLINE", null));
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        unsubscribe(event.getSessionId(), null);
    }

    @TransactionalEventListener
    public void membershipChanged(MembershipChange change) {
        if (!change.joined()) {
            synchronized (this) {
                sockets.values().removeIf(c -> c.member != null
                        && c.member.membershipId().equals(change.membershipId()));
            }
        }
        notify(change.roomId(), new Presence(change.membershipId(),
                change.joined() ? "JOINED" : "LEFT", change.displayName()));
    }

    private void notify(UUID room, Presence change) {
        broker.getObject().convertAndSend(topic(room),
                new Event("PRESENCE_CHANGED", room, Instant.now(), change));
    }
}
