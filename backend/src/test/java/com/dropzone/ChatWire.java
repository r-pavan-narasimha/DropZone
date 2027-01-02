package com.dropzone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Minimal STOMP 1.2 client for the embedded server in RoomApiIT. */
final class ChatWire implements WebSocket.Listener, AutoCloseable {
    private final ObjectMapper json;
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private final StringBuilder partial = new StringBuilder();
    private final WebSocket socket;

    ChatWire(HttpClient browser, int port, ObjectMapper json, String csrf) throws Exception {
        this.json = json;
        socket = browser.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
                .header("Origin", "http://127.0.0.1:5173").subprotocols("v12.stomp")
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws"), this).get(15, TimeUnit.SECONDS);
        write("CONNECT\naccept-version:1.2\nhost:127.0.0.1\nX-CSRF-TOKEN:" + csrf + "\n\n");
    }

    @Override
    public java.util.concurrent.CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        partial.append(data);
        if (last) {
            String frame = partial.toString().stripLeading();
            if (!frame.isEmpty()) received.add(frame);
            partial.setLength(0);
        }
        ws.request(1);
        return null;
    }

    private void write(String frame) throws Exception {
        socket.sendText(frame + '\0', true).get(10, TimeUnit.SECONDS);
    }

    void connected() throws Exception {
        assertThat(next().startsWith("CONNECTED")).isTrue();
        write("SUBSCRIBE\nid:private\ndestination:/user/queue/results\n\n");
    }

    void subscribe(String room) throws Exception {
        write("SUBSCRIBE\nid:room\ndestination:/topic/rooms/" + room + "/events\n\n");
    }

    void send(String room, String id, String text) throws Exception {
        String body = json.writeValueAsString(Map.of("clientMessageId", id, "text", text));
        write("SEND\ndestination:/app/rooms/" + room + "/messages\ncontent-type:application/json\n\n" + body);
    }

    private String next() throws Exception {
        String frame = received.poll(10, TimeUnit.SECONDS);
        if (frame == null) throw new AssertionError("No STOMP response");
        return frame;
    }

    void refused() throws Exception {
        for (int i = 0; i < 8; i++) {
            String frame = next();
            if (frame.startsWith("ERROR")) return;
            assertThat(frame.contains("MESSAGE_CREATED")).isFalse();
        }
        throw new AssertionError("Expected STOMP error");
    }

    JsonNode event(String type) throws Exception {
        for (int i = 0; i < 12; i++) {
            String frame = next();
            assertThat(frame.startsWith("MESSAGE")).isTrue();
            JsonNode event = json.readTree(frame.substring(frame.indexOf("\n\n") + 2, frame.indexOf('\0')));
            if (type.equals(event.path("type").asText())) return event.path("data");
        }
        throw new AssertionError("No matching event");
    }

    @Override
    public void close() {
        socket.abort();
    }
}
