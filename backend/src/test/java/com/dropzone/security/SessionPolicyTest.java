package com.dropzone.security;

import com.dropzone.session.service.SessionTokens;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static com.dropzone.security.RequestLimits.Action.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionPolicyTest {
    @Test
    void productionCookieAndCsrfAreSessionBound() {
        SessionTokens tokens = new SessionTokens(true);
        String token = tokens.generate();
        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
        assertThat(tokens.digest(token)).hasSize(32);
        assertThat(tokens.cookie(token)).startsWith("__Host-dz=").contains("HttpOnly", "Secure",
                "SameSite=Lax", "Max-Age=86400", "Path=/").doesNotContain("Domain=");
        assertThat(tokens.validCsrf(token, tokens.csrf(token))).isTrue();
        assertThat(tokens.validCsrf(tokens.generate(), tokens.csrf(token))).isFalse();
        assertThat(tokens.validCsrf(token, null)).isFalse();
        assertThat(tokens.validCsrf(token, token)).isFalse();
    }

    @Test
    void creationLimitsRefillAndDoNotShareTokensWithJoins() {
        AtomicLong clock = new AtomicLong();
        RequestLimits limits = new RequestLimits(clock::get);
        UUID session = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            assertThat(limits.retryAfter(CREATE, "ip", session)).isZero();
        }
        assertThat(limits.retryAfter(CREATE, "another", session)).isEqualTo(720);
        assertThat(limits.retryAfter(JOIN, "ip", session)).isZero();
        clock.addAndGet(720);
        assertThat(limits.retryAfter(CREATE, "ip", session)).isZero();
    }

    @Test
    void replacingCookiesDoesNotResetAddressLimits() {
        AtomicLong clock = new AtomicLong();
        RequestLimits limits = new RequestLimits(clock::get);
        for (int i = 0; i < 20; i++) {
            assertThat(limits.retryAfter(JOIN, "ip", UUID.randomUUID())).isZero();
            assertThat(limits.retryAfter(CREATE, "ip", UUID.randomUUID())).isZero();
        }
        assertThat(limits.retryAfter(JOIN, "ip", UUID.randomUUID())).isEqualTo(3);
        assertThat(limits.retryAfter(CREATE, "ip", UUID.randomUUID())).isEqualTo(180);
        clock.addAndGet(60);
        assertThat(limits.retryAfter(JOIN, "ip", UUID.randomUUID())).isZero();
    }
}
