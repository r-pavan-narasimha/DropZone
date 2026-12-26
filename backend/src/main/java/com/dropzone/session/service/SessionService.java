package com.dropzone.session.service;

import com.dropzone.session.entity.AnonymousSession;
import com.dropzone.session.repository.AnonymousSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Service
public class SessionService {
    private final AnonymousSessionRepository sessions;
    private final SessionTokens tokens;

    public SessionService(AnonymousSessionRepository sessions, SessionTokens tokens) {
        this.sessions = sessions;
        this.tokens = tokens;
    }

    @Transactional(readOnly = true)
    public Optional<AnonymousSession> resolve(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
            return Optional.empty();
        }
        return sessions.findByTokenHashAndExpiresAtAfter(tokens.digest(token), Instant.now());
    }

    @Transactional
    public Instant start(String token) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant expiry = now.plus(24, ChronoUnit.HOURS);
        sessions.save(new AnonymousSession(tokens.digest(token), now, expiry));
        return expiry;
    }
}
