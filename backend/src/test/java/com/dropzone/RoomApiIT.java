package com.dropzone;

import com.dropzone.messaging.repository.OutboxEventRepository;
import com.dropzone.room.service.RoomNames;
import com.dropzone.security.RequestLimits;
import com.dropzone.session.service.SessionTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "spring.flyway.locations=classpath:db/migration"})
class RoomApiIT {
    private static final String ORIGIN = "http://127.0.0.1:5173";

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", mysql::getJdbcUrl);
        properties.add("spring.datasource.username", mysql::getUsername);
        properties.add("spring.datasource.password", mysql::getPassword);
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate sql;
    @Autowired SessionTokens tokens;
    @Autowired OutboxEventRepository events;
    @MockitoSpyBean RoomNames names;
    @MockitoBean RequestLimits limits;

    @BeforeEach
    void independentLimitWindow() {
        RequestLimits window = new RequestLimits();
        org.mockito.Mockito.when(limits.retryAfter(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> window.retryAfter(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
    }

    private final class Browser implements AutoCloseable {
        private final CookieManager cookies = new CookieManager();
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies)
                .version(HttpClient.Version.HTTP_1_1).build();
        private String csrf;

        private HttpResponse<String> send(String method, String path, String body, String origin,
                                          String header) throws Exception {
            var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                    .timeout(Duration.ofSeconds(30));
            if (origin != null) {
                builder.header("Origin", origin);
            }
            if (header != null) {
                builder.header(path.equals("/session") ? "X-DropZone-Bootstrap" : "X-CSRF-TOKEN", header);
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
            }
            var request = builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body)).build();
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        }

        JsonNode check(int expected, String method, String path, String body) throws Exception {
            var response = send(method, path, body, ORIGIN, csrf);
            assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
            assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
            JsonNode data = mapper.readTree(response.body());
            if (expected >= 400) {
                assertThat(data.path("requestId").asText()).isNotBlank();
                assertThat(data.path("code").asText()).isNotBlank();
            }
            return data;
        }

        void bootstrap(int status) throws Exception {
            var response = send("POST", "/session", "{}", ORIGIN, "1");
            assertThat(response.statusCode()).isEqualTo(status);
            if (status == 201) {
                String cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
                assertThat(cookie.startsWith("dz-dev=") && cookie.contains("HttpOnly")
                        && cookie.contains("SameSite=Lax") && cookie.contains("Path=/")
                        && !cookie.contains("Secure") && !cookie.contains("Domain")).isTrue();
            }
            var data = mapper.readTree(response.body());
            assertThat(data.has("sessionId")).isFalse();
            csrf = data.path("csrfToken").asText();
            assertThat(csrf.length()).isEqualTo(43);
        }

        String token() {
            return cookies.getCookieStore().getCookies().getFirst().getValue();
        }

        JsonNode join(String code, int expected) throws Exception {
            return check(expected, "POST", "/rooms/join", mapper.writeValueAsString(java.util.Map.of("code", code)));
        }

        @Override
        public void close() {
            http.close();
        }
    }

    @Test
    void twoCookieJarsEnforceMembershipCsrfLeaveAndOwnerClosure() throws Exception {
        try (Browser creator = new Browser(); Browser guest = new Browser()) {
            assertThat(creator.send("POST", "/session", "{}", ORIGIN, null).statusCode()).isEqualTo(403);
            assertThat(creator.send("POST", "/session", "{}", "https://untrusted.invalid", "1").statusCode())
                    .isEqualTo(403);
            creator.bootstrap(201);
            String original = creator.token();
            String csrf = creator.csrf;
            creator.bootstrap(200);
            assertThat(original.equals(creator.token()) && csrf.equals(creator.csrf)).isTrue();
            assertThat(creator.send("POST", "/rooms", "{}", ORIGIN, null).statusCode()).isEqualTo(403);
            assertThat(creator.send("POST", "/rooms", "{}", null, csrf).statusCode()).isEqualTo(403);
            var room = creator.check(201, "POST", "/rooms", "{}");
            assertThat(room.at("/self/owner").asBoolean()).isTrue();
            assertThat(room.at("/self/displayName").asText()).isNotBlank();
            assertThat(room.path("lastSeq").isTextual()).isTrue();
            assertThat(lifetime(room)).isEqualTo(60);
            String code = room.get("code").asText();
            assertThat(code).matches("[A-Z]{5}");
            String path = "/rooms/" + room.get("roomId").asText();
            assertThat(creator.check(200, "GET", path + "/participants", null).get("items").size()).isOne();
            guest.check(401, "GET", path, null);
            guest.bootstrap(201);
            assertThat(guest.token().equals(original)).isFalse();
            assertThat(guest.send("POST", "/rooms", "{}", ORIGIN, csrf).statusCode()).isEqualTo(403);
            guest.check(404, "GET", path, null);
            guest.check(400, "GET", "/rooms/1-1-1-1-1", null);
            guest.check(400, "GET", path + "?code=" + code, null);
            assertThat(guest.send("POST", "/rooms/join", "{}", "https://untrusted.invalid",
                    guest.csrf).statusCode()).isEqualTo(403);
            guest.check(404, "GET", path + "/participants", null);
            guest.check(404, "GET", path + "/membership", null);
            guest.check(404, "POST", path + "/close", null);
            var joined = guest.join(" " + code.toLowerCase(Locale.ROOT) + " ", 200);
            assertThat(joined.at("/self/owner").asBoolean()).isFalse();
            assertThat(joined.at("/self/displayName")).isNotEqualTo(room.at("/self/displayName"));
            assertThat(guest.join(code, 200).get("self")).isEqualTo(joined.get("self"));
            assertThat(guest.check(200, "GET", path + "/membership", null)).isEqualTo(joined.get("self"));
            assertThat(guest.check(200, "GET", path + "/participants", null).get("items").size()).isEqualTo(2);
            guest.check(403, "POST", path + "/close", null);
            assertThat(guest.send("DELETE", path + "/membership", null, ORIGIN, null).statusCode()).isEqualTo(403);
            guest.check(204, "DELETE", path + "/membership", null);
            guest.check(404, "GET", path, null);
            guest.check(404, "DELETE", path + "/membership", null);
            assertThat(guest.join(code, 200).at("/self/membershipId")).isNotEqualTo(joined.at("/self/membershipId"));
            creator.check(204, "POST", path + "/close", null);
            creator.check(410, "POST", path + "/close", null);
            guest.check(410, "GET", path, null);
            guest.join(code, 404);
            assertThat(events.findByRoomId(UUID.fromString(room.get("roomId").asText()))).isPresent();
        }
    }

    private long lifetime(JsonNode room) {
        return Duration.between(Instant.parse(room.get("createdAt").asText()),
                Instant.parse(room.get("expiresAt").asText())).toMinutes();
    }

    @Test
    void twoIndependentClientsRaceForSeatTen() throws Exception {
        try (Browser creator = new Browser(); Browser a = new Browser(); Browser b = new Browser()) {
            creator.bootstrap(201);
            JsonNode room = creator.check(201, "POST", "/rooms", "{}");
            String code = room.get("code").asText();
            for (int i = 0; i < 8; i++) {
                try (Browser participant = new Browser()) {
                    participant.bootstrap(201);
                    participant.join(code, 200);
                }
            }
            a.bootstrap(201);
            b.bootstrap(201);
            String body = mapper.writeValueAsString(java.util.Map.of("code", code));
            CyclicBarrier start = new CyclicBarrier(2);
            try (var workers = Executors.newFixedThreadPool(2)) {
                var first = workers.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return a.send("POST", "/rooms/join", body, ORIGIN, a.csrf);
                });
                var second = workers.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return b.send("POST", "/rooms/join", body, ORIGIN, b.csrf);
                });
                var left = first.get(35, TimeUnit.SECONDS);
                var right = second.get(35, TimeUnit.SECONDS);
                assertThat(java.util.List.of(left.statusCode(), right.statusCode())).containsExactlyInAnyOrder(200, 409);
                var refused = left.statusCode() == 409 ? left : right;
                assertThat(mapper.readTree(refused.body()).get("code").asText()).isEqualTo("ROOM_FULL");
            }
            assertThat(creator.join(code, 200).get("self")).isEqualTo(room.get("self"));
            String path = "/rooms/" + room.get("roomId").asText() + "/participants";
            assertThat(creator.check(200, "GET", path, null).get("items").size()).isEqualTo(10);
        }
    }

    @Test
    void duplicateDisplayNameIsRetriedWithoutConsumingAnExtraSeat() throws Exception {
        try (Browser a = new Browser(); Browser b = new Browser()) {
            a.bootstrap(201);
            b.bootstrap(201);
            doReturn("Amber Owl 1000", "Amber Owl 1000", "Indigo Fox 2000").when(names).displayName();
            var room = a.check(201, "POST", "/rooms", "{}");
            var joined = b.join(room.get("code").asText(), 200);
            assertThat(joined.at("/self/displayName").asText()).isEqualTo("Indigo Fox 2000");
            String path = "/rooms/" + room.get("roomId").asText();
            assertThat(a.check(200, "GET", path + "/participants", null).get("items").size()).isEqualTo(2);
        }
    }

    @Test
    void validationAndRateLimits() throws Exception {
        try (Browser client = new Browser()) {
            client.bootstrap(201);
            for (String value : java.util.List.of("0", "1441", "1.5", "\"30\"", "null")) {
                JsonNode error = client.check(400, "POST", "/rooms", "{\"lifetimeMinutes\":" + value + "}");
                assertThat(error.get("code").asText()).isEqualTo("VALIDATION_FAILED");
            }
            var limited = client.send("POST", "/rooms", "{}", ORIGIN, client.csrf);
            assertThat(limited.statusCode()).isEqualTo(429);
            assertThat(limited.headers().firstValue("Retry-After")).isPresent();
            client.join("AB1DE", 400);
            client.join("ABCDEF", 400);
            client.join("ÄBCDE", 400);
            client.check(400, "POST", "/rooms/join", "{\"code\":\"ABCDE\",\"role\":\"owner\"}");
            client.check(400, "POST", "/rooms/join", "{\"code\":\"ABCDE\",\"code\":\"ABCDE\"}");
            client.join("ABCDE", 429);
        }
    }

    @Test
    void ownerCannotRegainPrivilegesByRejoiningAndExpiredSessionsAreRejected() throws Exception {
        try (Browser client = new Browser()) {
            client.bootstrap(201);
            String raw = client.token();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM sessions WHERE token_hash=?", Integer.class,
                    tokens.digest(raw))).isOne();
            JsonNode room = client.check(201, "POST", "/rooms", "{\"lifetimeMinutes\":1440}");
            assertThat(lifetime(room)).isEqualTo(1440);
            String path = "/rooms/" + room.get("roomId").asText();
            client.check(204, "DELETE", path + "/membership", null);
            assertThat(client.join(room.get("code").asText(), 200).at("/self/owner").asBoolean()).isFalse();
            client.check(403, "POST", path + "/close", null);
            sql.update("""
                    UPDATE sessions SET created_at=UTC_TIMESTAMP(6) - INTERVAL 1 HOUR,
                    expires_at=UTC_TIMESTAMP(6) WHERE token_hash=?
                    """, tokens.digest(raw));
            client.check(401, "GET", path, null);
            client.bootstrap(201);
            assertThat(client.token().equals(raw)).isFalse();
            client.check(404, "GET", path, null);
        }
    }

    @Test
    void codeCollisionsRetryInFreshTransactionsAndExpiredRoomsDenyAccess() throws Exception {
        try (Browser client = new Browser()) {
            client.bootstrap(201);
            doReturn("ZEBRA", "ZEBRA", "OKAPI").when(names).invitation();
            var first = client.check(201, "POST", "/rooms", "{\"lifetimeMinutes\":1}");
            assertThat(first.get("code").asText()).isEqualTo("ZEBRA");
            assertThat(lifetime(first)).isOne();
            assertThat(client.check(201, "POST", "/rooms", "{}").get("code").asText()).isEqualTo("OKAPI");
            String path = "/rooms/" + first.get("roomId").asText();
            sql.update("""
                    UPDATE rooms SET created_at=UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE,
                    expires_at=UTC_TIMESTAMP(6) WHERE id=UUID_TO_BIN(?)
                    """, first.get("roomId").asText());
            client.check(410, "GET", path, null);
            client.check(410, "GET", path + "/participants", null);
            client.check(410, "GET", path + "/membership", null);
            client.check(410, "DELETE", path + "/membership", null);
            client.check(410, "POST", path + "/close", null);
            client.join("ZEBRA", 404);
        }
    }

    @Test
    void committedMessagesReachPeersAndRecoverOnceBySequence() throws Exception {
        try (Browser owner = new Browser(); Browser peer = new Browser()) {
            owner.bootstrap(201);
            peer.bootstrap(201);
            var created = owner.check(201, "POST", "/rooms", "{}");
            String id = created.path("roomId").asText();
            String path = "/rooms/" + id;
            String history = path + "/messages";
            peer.check(404, "GET", history, null);
            peer.join(created.get("code").asText(), 200);
            try (var a = new ChatWire(owner.http, port, mapper, owner.csrf);
                 var b = new ChatWire(peer.http, port, mapper, peer.csrf)) {
                a.connected();
                b.connected();
                a.subscribe(id);
                b.subscribe(id);
                org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(8)).until(() ->
                        owner.check(200, "GET", path + "/participants", null)
                                .get("onlineMembershipIds").size() == 2);

                String key = UUID.randomUUID().toString();
                String text = "🙂".repeat(2000);
                a.send(id, key, text);
                var accepted = a.event("MESSAGE_ACCEPTED");
                var delivered = b.event("MESSAGE_CREATED");
                assertThat(delivered.path("messageId")).isEqualTo(accepted.path("messageId"));
                assertThat(delivered.at("/author/membershipId")).isEqualTo(created.at("/self/membershipId"));
                assertThat(delivered.path("text").asText()).isEqualTo(text);
                assertThat(peer.check(200, "GET", history, null).at("/items/0")).isEqualTo(delivered);

                a.send(id, key, text);
                assertThat(a.event("MESSAGE_ACCEPTED")).isEqualTo(accepted);
                a.send(id, key, "different");
                assertThat(a.event("MESSAGE_REJECTED").path("code").asText()).isEqualTo("KEY_CONFLICT");
                for (String invalid : new String[]{"  ", text + "x"}) {
                    a.send(id, UUID.randomUUID().toString(), invalid);
                    assertThat(a.event("MESSAGE_REJECTED").path("code").asText()).isEqualTo("VALIDATION_FAILED");
                }
                a.send(id, UUID.randomUUID().toString(), "second");
                assertThat(a.event("MESSAGE_ACCEPTED").path("seq").asText()).isEqualTo("2");
                var first = peer.check(200, "GET", history + "?afterSeq=0&limit=1", null);
                assertThat(first.path("hasMore").asBoolean()).isTrue();
                assertThat(first.path("highWaterSeq").asText()).isEqualTo("2");
                var next = peer.check(200, "GET", history + "?afterSeq=1&throughSeq=2", null);
                assertThat(next.path("items").size()).isOne();
                assertThat(next.at("/items/0/text").asText()).isEqualTo("second");
                for (String query : new String[]{"limit=101", "limit=1&limit=2", "afterSeq=3", "extra=0"}) {
                    peer.check(400, "GET", history + "?" + query, null);
                }
                peer.check(204, "DELETE", path + "/membership", null);
                peer.check(404, "GET", history, null);
                b.send(id, UUID.randomUUID().toString(), "late");
                b.refused();
                assertThat(owner.check(200, "GET", history, null).path("items").size()).isEqualTo(2);
            }
        }
    }

    @Test
    void upgradeRequiresAValidCookieAndExactOrigin() throws Exception {
        try (Browser browser = new Browser()) {
            URI url = URI.create("ws://127.0.0.1:" + port + "/ws");
            for (int status : new int[]{401, 403}) {
                if (status == 403) browser.bootstrap(201);
                var response = browser.http.newWebSocketBuilder()
                        .header("Origin", status == 401 ? ORIGIN : "https://untrusted.invalid")
                        .buildAsync(url, new java.net.http.WebSocket.Listener() {});
                try {
                    response.get(10, TimeUnit.SECONDS).abort();
                    throw new AssertionError("Invalid upgrade was allowed");
                } catch (java.util.concurrent.ExecutionException ex) {
                    var failure = (java.net.http.WebSocketHandshakeException) ex.getCause();
                    assertThat(failure.getResponse().statusCode()).isEqualTo(status);
                }
            }
        }
    }

    @Test
    void websocketRejectsForgedCsrfForeignSubscriptionCrossRoomSendAndExpiry() throws Exception {
        try (Browser a = new Browser(); Browser b = new Browser()) {
            a.bootstrap(201);
            b.bootstrap(201);
            String room = a.check(201, "POST", "/rooms", "{}").get("roomId").asText();
            String other = b.check(201, "POST", "/rooms", "{}").get("roomId").asText();
            try (var forged = new ChatWire(b.http, port, mapper, a.csrf)) {
                forged.refused();
            }
            try (var foreign = new ChatWire(b.http, port, mapper, b.csrf)) {
                foreign.connected();
                foreign.subscribe(room);
                foreign.refused();
            }
            try (var sender = new ChatWire(b.http, port, mapper, b.csrf)) {
                sender.connected();
                sender.subscribe(other);
                sender.send(room, UUID.randomUUID().toString(), "unauthorized");
                sender.refused();
            }
            String path = "/rooms/" + room;
            assertThat(a.check(200, "GET", path + "/messages", null).path("items").size()).isZero();
            try (var owner = new ChatWire(a.http, port, mapper, a.csrf)) {
                owner.connected();
                owner.subscribe(room);
                org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(8)).until(() ->
                        a.check(200, "GET", path + "/participants", null)
                                .get("onlineMembershipIds").size() == 1);
                sql.update("""
                        UPDATE rooms SET created_at=UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE,
                        expires_at=UTC_TIMESTAMP(6) WHERE id=UUID_TO_BIN(?)
                        """, room);
                a.check(410, "GET", path + "/messages", null);
                owner.send(room, UUID.randomUUID().toString(), "after deadline");
                owner.refused();
            }
        }
    }
}
