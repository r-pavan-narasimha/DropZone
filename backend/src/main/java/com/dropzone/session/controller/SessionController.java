package com.dropzone.session.controller;

import com.dropzone.session.dto.SessionView;
import com.dropzone.session.service.SessionService;
import com.dropzone.session.service.SessionTokens;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
public class SessionController {
    public record Bootstrap() {}

    private final SessionService sessions;
    private final SessionTokens tokens;

    public SessionController(SessionService sessions, SessionTokens tokens) {
        this.sessions = sessions;
        this.tokens = tokens;
    }

    @PostMapping(value = "/api/v1/session", consumes = "application/json")
    public ResponseEntity<SessionView> bootstrap(@RequestBody Bootstrap body, HttpServletRequest request) {
        String existing = tokens.read(request);
        var session = sessions.resolve(existing);
        if (session.isPresent()) {
            return ResponseEntity.ok(new SessionView(tokens.csrf(existing), session.get().getExpiresAt(), Instant.now()));
        }
        String token = tokens.generate();
        Instant expiry = sessions.start(token);
        return ResponseEntity.status(201).header(HttpHeaders.SET_COOKIE, tokens.cookie(token))
                .body(new SessionView(tokens.csrf(token), expiry, Instant.now()));
    }
}
