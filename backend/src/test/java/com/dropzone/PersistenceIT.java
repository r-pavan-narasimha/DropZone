package com.dropzone;

import com.dropzone.chat.repository.MessageRepository;
import com.dropzone.chat.service.MessageTransactions;
import com.dropzone.file.entity.SharedFile;
import com.dropzone.file.repository.SharedFileRepository;
import com.dropzone.file.repository.StorageReservationRepository;
import com.dropzone.file.service.UploadTransactions;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.membership.entity.Membership;
import com.dropzone.membership.repository.MembershipRepository;
import com.dropzone.messaging.entity.OutboxEvent;
import com.dropzone.messaging.repository.OutboxEventRepository;
import com.dropzone.room.entity.Room;
import com.dropzone.room.repository.RoomRepository;
import com.dropzone.room.service.RoomTransactions;
import com.dropzone.session.entity.AnonymousSession;
import com.dropzone.session.repository.AnonymousSessionRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration")
class PersistenceIT {
    private static final Instant START = Instant.parse("2026-01-01T00:00:00.123456Z");
    private static final PageRequest PAGE = PageRequest.of(0, 100);
    private static final String MIME = "application/octet-stream";

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", mysql::getJdbcUrl);
        properties.add("spring.datasource.username", mysql::getUsername);
        properties.add("spring.datasource.password", mysql::getPassword);
    }

    @Autowired RoomRepository rooms;
    @Autowired AnonymousSessionRepository sessions;
    @Autowired MembershipRepository members;
    @Autowired MessageRepository messages;
    @Autowired SharedFileRepository files;
    @Autowired StorageReservationRepository reservations;
    @Autowired OutboxEventRepository events;
    @Autowired RoomTransactions roomWrites;
    @Autowired MessageTransactions chat;
    @Autowired UploadTransactions uploads;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate sql;

    private AnonymousSession session() {
        byte[] hash = new byte[32];
        java.util.concurrent.ThreadLocalRandom.current().nextBytes(hash);
        Instant now = Instant.now();
        return sessions.saveAndFlush(new AnonymousSession(hash, now.minusSeconds(5), now.plusSeconds(3600)));
    }

    private MemberScope create(String code) {
        return roomWrites.insertWithCreator(code, 60, session().getId(), "Creator");
    }

    @Test
    void productionMigrationAndUtcRoundTrip(@Autowired Flyway flyway) {
        flyway.validate();
        assertThat(flyway.info().applied()).hasSize(2);
        assertThat(flyway.info().current().getVersion().toString()).isEqualTo("2");
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(sql.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        assertThat(sql.queryForObject("SELECT @@transaction_isolation", String.class)).isEqualTo("READ-COMMITTED");
        Room room = rooms.saveAndFlush(new Room("TIMES", START, START.plusSeconds(86400)));
        assertThat(rooms.findById(room.getId()).orElseThrow().getCreatedAt()).isEqualTo(START);
        assertThat(sql.queryForObject("SELECT CAST(created_at AS CHAR) FROM rooms WHERE code='TIMES'", String.class))
                .isEqualTo("2026-01-01 00:00:00.123456");
    }

    @Test
    void codeRemainsUniqueUntilPurgeAndLimitsAreEnforcedInMysql() {
        Room old = rooms.saveAndFlush(new Room("REUSE", START, START.plusSeconds(60)));
        assertThat(rooms.findActiveId("REUSE", START.plusSeconds(59))).contains(old.getId());
        assertThat(rooms.findActiveId("REUSE", START.plusSeconds(60))).isEmpty();
        assertThat(rooms.findDue(START.plusSeconds(60), PAGE)).contains(old.getId());
        assertThatThrownBy(() -> create("REUSE")).isInstanceOf(DataIntegrityViolationException.class);
        rooms.deleteById(old.getId());
        assertThat(create("REUSE").roomId()).isNotEqualTo(old.getId());

        for (String set : List.of("code='abcde'", "code='AB1DE'", "code='ABCD'", "participant_capacity=11",
                "storage_limit=100000001", "used_bytes=-1", "used_bytes=99999999, reserved_bytes=2",
                "expires_at=created_at + INTERVAL 61 SECOND", "expires_at=created_at + INTERVAL 25 HOUR")) {
            assertThatThrownBy(() -> sql.update("UPDATE rooms SET " + set + " WHERE code='REUSE'"))
                    .as(set).hasRootCauseInstanceOf(java.sql.SQLException.class);
        }
    }

    @Test
    void tokenLookupAndActiveMembershipAreUnique() {
        byte[] digest = new byte[32];
        AnonymousSession session = sessions.saveAndFlush(new AnonymousSession(digest, START, START.plusSeconds(60)));
        assertThat(sessions.findByTokenHashAndExpiresAtAfter(digest, START)).isPresent();
        assertThat(sessions.findByTokenHashAndExpiresAtAfter(digest, START.plusSeconds(60))).isEmpty();
        assertThatThrownBy(() -> sessions.saveAndFlush(new AnonymousSession(digest, START, START.plusSeconds(5))))
                .isInstanceOf(DataIntegrityViolationException.class);

        MemberScope first = create("SEATS");
        assertThat(roomWrites.admitByCode("SEATS", first.sessionId(), "Ignored")).isEqualTo(first);
        AnonymousSession current = sessions.findById(first.sessionId()).orElseThrow();
        assertThatThrownBy(() -> members.saveAndFlush(new Membership(first.roomId(), current, "Other", Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
        roomWrites.leave(first);
        MemberScope next = roomWrites.admitByCode("SEATS", first.sessionId(), "New");
        assertThat(next.membershipId()).isNotEqualTo(first.membershipId());
        assertThat(members.countActive(first.roomId())).isOne();
        assertThatThrownBy(() -> chat.append(first, UUID.randomUUID(), "stale"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void messageReplayOrderingAndRollback() {
        MemberScope member = create("WORDS");
        UUID key = UUID.randomUUID();
        String text = "😀".repeat(2000);
        UUID id = chat.append(member, key, text);
        assertThat(chat.append(member, key, text)).isEqualTo(id);
        assertThatThrownBy(() -> chat.append(member, key, "changed")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chat.append(member, UUID.randomUUID(), text + "x"))
                .isInstanceOf(IllegalArgumentException.class);
        tx.executeWithoutResult(status -> {
            chat.append(member, UUID.randomUUID(), "rollback");
            messages.flush();
            status.setRollbackOnly();
        });
        UUID second = chat.append(member, UUID.randomUUID(), "next");
        var page = chat.history(member, 1, 2, 1);
        assertThat(page).hasSize(1);
        assertThat(page.getFirst().messageId()).isEqualTo(second);
        assertThat(page.getFirst().membershipId()).isEqualTo(member.membershipId());
        assertThat(messages.history(member.roomId(), 0, 1, PAGE).getFirst().text()).isEqualTo(text);
        assertThat(rooms.findById(member.roomId()).orElseThrow().getLastSeq()).isEqualTo(2);
        assertThatThrownBy(() -> sql.update("UPDATE messages SET seq=1 WHERE id=UUID_TO_BIN(?)", second.toString()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> sql.update("UPDATE messages SET client_message_id=UUID_TO_BIN(?) WHERE id=UUID_TO_BIN(?)",
                key.toString(), second.toString())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void crossRoomReferencesAndParentDeletionAreRejected() {
        MemberScope member = create("FIRST");
        MemberScope other = create("OTHER");
        UUID message = chat.append(member, UUID.randomUUID(), "test");
        UUID upload = uploads.reserve(member, UUID.randomUUID(), "data", 12, MIME);
        assertThatThrownBy(() -> sql.update("UPDATE messages SET room_id=UUID_TO_BIN(?) WHERE id=UUID_TO_BIN(?)",
                other.roomId().toString(), message.toString())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> sql.update("UPDATE files SET membership_id=UUID_TO_BIN(?) WHERE id=UUID_TO_BIN(?)",
                other.membershipId().toString(), upload.toString())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> sql.update("UPDATE storage_reservations SET reserved_bytes=13 WHERE file_id=UUID_TO_BIN(?)",
                upload.toString())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> rooms.deleteById(member.roomId())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> uploads.complete(other, upload, 12, null)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void filesAreInvisibleUntilFinalizedAndAccountingIsIdempotent() {
        MemberScope actor = create("FILES");
        UUID key = UUID.randomUUID();
        UUID id = uploads.reserve(actor, key, "a.txt", 10_000_000, MIME);
        assertThat(uploads.reserve(actor, key, "a.txt", 10_000_000, MIME)).isEqualTo(id);
        assertThatThrownBy(() -> uploads.reserve(actor, key, "a.txt", 2, MIME))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> uploads.reserve(actor, UUID.randomUUID(), "b", 10_000_001, MIME))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(uploads.readyPage(actor, null, null, 5)).isEmpty();
        assertThatThrownBy(() -> uploads.complete(actor, id, 10, null)).isInstanceOf(IllegalStateException.class);
        byte[] checksum = new byte[32];
        uploads.complete(actor, id, 10_000_000, checksum);
        uploads.complete(actor, id, 10_000_000, checksum);
        assertThat(uploads.beginRelease(actor.roomId(), id)).isFalse();
        SharedFile ready = files.findByRoomIdAndIdAndState(actor.roomId(), id, SharedFile.State.READY).orElseThrow();
        assertThat(ready.getObjectKey()).isEqualTo("rooms/" + actor.roomId() + "/" + id);
        assertThat(ready.getChecksum()).containsExactly(checksum);
        assertThat(uploads.readyPage(actor, null, null, 1).getFirst().fileId()).isEqualTo(id);
        assertThat(files.readyPage(actor.roomId(), ready.getCreatedAt(), id, PAGE)).isEmpty();

        UUID failed = uploads.reserve(actor, UUID.randomUUID(), "b.txt", 9, MIME);
        assertThat(uploads.beginRelease(actor.roomId(), failed)).isTrue();
        assertThatThrownBy(() -> uploads.complete(actor, failed, 9, null)).isInstanceOf(IllegalStateException.class);
        assertThat(rooms.findById(actor.roomId()).orElseThrow().getReservedBytes()).isEqualTo(9);
        uploads.releaseAfterDeletion(actor.roomId(), failed);
        uploads.releaseAfterDeletion(actor.roomId(), failed);
        Room room = rooms.findById(actor.roomId()).orElseThrow();
        assertThat(room.getReservedBytes()).isZero();
        assertThat(room.getUsedBytes()).isEqualTo(10_000_000);
    }

    @Test
    void staleReservationsAndRevokedSessionsCannotPublish() {
        MemberScope actor = create("STALE");
        UUID file = uploads.reserve(actor, UUID.randomUUID(), "a", 7, MIME);
        sql.update("""
                UPDATE storage_reservations SET created_at=UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE,
                deadline=UTC_TIMESTAMP(6) WHERE file_id=UUID_TO_BIN(?)
                """, file.toString());
        assertThat(reservations.staleHolds(Instant.now(), PAGE)).extracting("roomId").contains(actor.roomId());
        assertThatThrownBy(() -> uploads.complete(actor, file, 7, null)).isInstanceOf(IllegalStateException.class);
        sql.update("""
                UPDATE sessions SET created_at=UTC_TIMESTAMP(6) - INTERVAL 1 HOUR,
                expires_at=UTC_TIMESTAMP(6) WHERE id=UUID_TO_BIN(?)
                """, actor.sessionId().toString());
        assertThatThrownBy(() -> uploads.reserve(actor, UUID.randomUUID(), "b", 1, MIME))
                .isInstanceOf(IllegalStateException.class);
        roomWrites.admitByCode("STALE", session().getId(), "Replacement");
        assertThat(members.countActive(actor.roomId())).isOne();
    }

    @Test
    void expirationAndOutboxCommitTogetherAndStaleClaimsAreFenced() {
        UUID id = rooms.saveAndFlush(new Room("EVENT", START, START.plusSeconds(60))).getId();
        tx.executeWithoutResult(status -> {
            assertThat(roomWrites.recordExpiry(id)).isTrue();
            events.flush();
            status.setRollbackOnly();
        });
        assertThat(events.findByRoomId(id)).isEmpty();
        assertThat(rooms.findById(id).orElseThrow().getState()).isEqualTo(Room.State.ACTIVE);
        assertThat(roomWrites.recordExpiry(id)).isTrue();
        assertThat(roomWrites.recordExpiry(id)).isFalse();
        OutboxEvent event = events.findByRoomId(id).orElseThrow();
        assertThat(event.payload().type()).isEqualTo("room.expired.v1");
        assertThat(event.payload().roomId()).isEqualTo(id);
        Instant now = event.getOccurredAt().plusSeconds(1);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        tx.executeWithoutResult(status -> events.lockDue(now, 1).getFirst().claim(first, now, now.plusSeconds(5)));
        tx.executeWithoutResult(status -> assertThat(events.lockDue(now, 1)).isEmpty());
        tx.executeWithoutResult(status -> events.lockDue(now.plusSeconds(6), 1).getFirst()
                .claim(second, now.plusSeconds(6), now.plusSeconds(20)));
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> events.lockById(event.getId()).orElseThrow()
                .published(first, now.plusSeconds(7)))).isInstanceOf(IllegalStateException.class);
        tx.executeWithoutResult(status -> events.lockById(event.getId()).orElseThrow()
                .retry(second, now.plusSeconds(8), now.plusSeconds(30)));
        tx.executeWithoutResult(status -> {
            assertThat(events.lockDue(now.plusSeconds(29), 1)).isEmpty();
            OutboxEvent due = events.lockDue(now.plusSeconds(30), 1).getFirst();
            due.claim(second, now.plusSeconds(30), now.plusSeconds(40));
            due.published(second, now.plusSeconds(35));
        });
        assertThat(events.findById(event.getId()).orElseThrow().getAttempts()).isEqualTo(3);
        tx.executeWithoutResult(status -> assertThat(events.lockDue(now.plusSeconds(60), 1)).isEmpty());
    }

    @Test
    void databaseFailureRollsBackTheWholeReservation() {
        MemberScope actor = create("ABORT");
        UUID key = UUID.randomUUID();
        assertThatThrownBy(() -> uploads.reserve(actor, key, "file", 123, ""))
                .hasRootCauseInstanceOf(java.sql.SQLException.class);
        assertThat(files.findByUploaderIdAndRequestId(actor.membershipId(), key)).isEmpty();
        assertThat(rooms.findById(actor.roomId()).orElseThrow().getReservedBytes()).isZero();
        assertThat(uploads.reserve(actor, key, "file", 123, MIME)).isNotNull();
    }

    @Test
    void cleanupLeaseCanOnlyBeTakenOverAfterItsDeadline() {
        UUID id = rooms.saveAndFlush(new Room("LEASE", START, START.plusSeconds(60))).getId();
        Instant now = START.plusSeconds(90);
        UUID first = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            Room room = rooms.lockById(id).orElseThrow();
            assertThat(room.claimCleanup(first, now, now.plusSeconds(10))).isFalse();
            assertThat(room.expireIfDue(now)).isTrue();
            assertThat(room.claimCleanup(first, now, now.plusSeconds(10))).isTrue();
        });
        tx.executeWithoutResult(status -> {
            Room room = rooms.lockById(id).orElseThrow();
            assertThat(room.claimCleanup(next, now.plusSeconds(9), now.plusSeconds(30))).isFalse();
            assertThat(room.claimCleanup(next, now.plusSeconds(10), now.plusSeconds(30))).isTrue();
        });
        Room leased = rooms.findById(id).orElseThrow();
        assertThat(leased.getCleanupOwner()).isEqualTo(next);
        assertThat(leased.getCleanupAttempts()).isEqualTo(2);
    }

    @Test
    void competingJoinsCannotBothTakeTheTenthSeat() throws Exception {
        MemberScope creator = create("FINAL");
        for (int i = 0; i < 8; i++) {
            roomWrites.admitByCode("FINAL", session().getId(), "Member" + i);
        }
        UUID a = session().getId();
        UUID b = session().getId();
        assertThat(race(() -> roomWrites.admitByCode("FINAL", a, "A"),
                () -> roomWrites.admitByCode("FINAL", b, "B"))).containsExactlyInAnyOrder("OK", "Room full");
        assertThat(members.countActive(creator.roomId())).isEqualTo(10);
        assertThat(roomWrites.admitByCode("FINAL", creator.sessionId(), "Repeat")).isEqualTo(creator);
    }

    @Test
    void competingUploadsCannotBothTakeTheLastTenMegabytes() throws Exception {
        MemberScope actor = create("BYTES");
        MemberScope other = roomWrites.admitByCode("BYTES", session().getId(), "Other");
        for (int i = 0; i < 9; i++) {
            UUID id = uploads.reserve(actor, UUID.randomUUID(), "x", 10_000_000, MIME);
            uploads.complete(actor, id, 10_000_000, null);
        }
        assertThat(race(() -> uploads.reserve(actor, UUID.randomUUID(), "a", 10_000_000, MIME),
                () -> uploads.reserve(other, UUID.randomUUID(), "b", 10_000_000, MIME)))
                .containsExactlyInAnyOrder("OK", "Storage limit reached");
        Room room = rooms.findById(actor.roomId()).orElseThrow();
        assertThat(room.getUsedBytes()).isEqualTo(90_000_000);
        assertThat(room.getReservedBytes()).isEqualTo(10_000_000);
        assertThat(sql.queryForObject("""
                SELECT SUM(reserved_bytes) FROM storage_reservations
                WHERE room_id=UUID_TO_BIN(?) AND state IN ('HELD','CONSUMED')
                """, Long.class, actor.roomId().toString())).isEqualTo(100_000_000);
    }

    @Test
    void concurrentReplayAppendsOnceAndExpiryBlocksReadsBeforeCleanup() throws Exception {
        MemberScope actor = create("RACER");
        UUID key = UUID.randomUUID();
        Runnable append = () -> chat.append(actor, key, "same");
        assertThat(race(append, append)).containsExactly("OK", "OK");
        assertThat(chat.history(actor, 0, 1, 10)).hasSize(1);
        assertThat(rooms.findById(actor.roomId()).orElseThrow().getLastSeq()).isOne();
        sql.update("""
                UPDATE rooms SET created_at=UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE,
                expires_at=UTC_TIMESTAMP(6) WHERE id=UUID_TO_BIN(?)
                """, actor.roomId().toString());
        assertThatThrownBy(() -> chat.history(actor, 0, 1, 10)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> uploads.readyPage(actor, null, null, 10)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> chat.append(actor, key, "same")).isInstanceOf(IllegalStateException.class);
    }

    private List<String> race(Runnable a, Runnable b) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(contender(barrier, a));
            var right = pool.submit(contender(barrier, b));
            return List.of(left.get(30, TimeUnit.SECONDS), right.get(30, TimeUnit.SECONDS));
        }
    }

    private Callable<String> contender(CyclicBarrier barrier, Runnable work) {
        return () -> {
            try {
                tx.executeWithoutResult(status -> {
                    sql.queryForObject("SELECT CONNECTION_ID()", Long.class);
                    try {
                        barrier.await(10, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                    work.run();
                });
                return "OK";
            } catch (IllegalStateException rejected) {
                return rejected.getMessage();
            }
        };
    }
}
