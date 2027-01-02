package com.dropzone.security;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

@Component
public class RequestLimits {
    public enum Action {
        BOOTSTRAP(30, 0, 60), CREATE(20, 5, 3600), JOIN(20, 5, 60), READ(0, 120, 60),
        UPGRADE(30, 0, 60), CHAT_MEMBER(10, 0, 10), CHAT_SESSION(0, 60, 60);

        final int perAddress;
        final int perSession;
        final int period;

        Action(int perAddress, int perSession, int period) {
            this.perAddress = perAddress;
            this.perSession = perSession;
            this.period = period;
        }
    }

    private record Key(Action action, Object identity) {}
    private record Bucket(double tokens, long updated) {}

    private final Map<Key, Bucket> buckets = new HashMap<>();
    private final LongSupplier seconds;
    private long sweepAt;

    public RequestLimits() {
        this(() -> System.nanoTime() / 1_000_000_000L);
    }

    RequestLimits(LongSupplier seconds) {
        this.seconds = seconds;
        sweepAt = seconds.getAsLong() + 60;
    }

    public synchronized int retryAfter(Action action, String address, UUID session) {
        long now = seconds.getAsLong();
        if (now >= sweepAt) {
            buckets.entrySet().removeIf(e -> now - e.getValue().updated >= e.getKey().action.period);
            sweepAt = now + 60;
        }
        int wait = take(new Key(action, address), action.perAddress, now);
        if (wait > 0 || session == null) {
            return wait;
        }
        return take(new Key(action, session), action.perSession, now);
    }

    private int take(Key key, int capacity, long now) {
        if (capacity == 0) {
            return 0;
        }
        Bucket old = buckets.get(key);
        if (old == null && buckets.size() >= 20_000) {
            return 60;
        }
        double rate = (double) capacity / key.action.period;
        double tokens = old == null ? capacity : Math.min(capacity, old.tokens + (now - old.updated) * rate);
        if (tokens < 1) {
            return (int) Math.ceil((1 - tokens) / rate);
        }
        buckets.put(key, new Bucket(tokens - 1, now));
        return 0;
    }
}
