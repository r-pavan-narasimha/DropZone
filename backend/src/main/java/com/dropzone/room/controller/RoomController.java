package com.dropzone.room.controller;

import com.dropzone.room.dto.RoomApi.*;
import com.dropzone.room.service.AdmissionService;
import com.dropzone.room.service.RoomService;
import com.dropzone.session.service.SessionTokens;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/rooms")
public class RoomController {
    private final AdmissionService admissions;
    private final RoomService rooms;
    private final SessionTokens tokens;

    public RoomController(AdmissionService admissions, RoomService rooms, SessionTokens tokens) {
        this.admissions = admissions;
        this.rooms = rooms;
        this.tokens = tokens;
    }

    @PostMapping(consumes = "application/json")
    public ResponseEntity<RoomView> create(@AuthenticationPrincipal UUID session, @Valid @RequestBody Create body,
                                           HttpServletRequest request) {
        RoomView room = admissions.create(session, body.getLifetimeMinutes());
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, tokens.cookie(tokens.read(request))).body(room);
    }

    @PostMapping(value = "/join", consumes = "application/json")
    public ResponseEntity<RoomView> join(@AuthenticationPrincipal UUID session, @Valid @RequestBody Join body,
                                         HttpServletRequest request) {
        RoomView room = admissions.join(session, body.code());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, tokens.cookie(tokens.read(request))).body(room);
    }

    @GetMapping("/{roomId}")
    public RoomView info(@AuthenticationPrincipal UUID session, @PathVariable UUID roomId) {
        return rooms.info(roomId, session);
    }

    @GetMapping("/{roomId}/membership")
    public Member membership(@AuthenticationPrincipal UUID session, @PathVariable UUID roomId) {
        return rooms.info(roomId, session).self();
    }

    @GetMapping("/{roomId}/participants")
    public Participants participants(@AuthenticationPrincipal UUID session, @PathVariable UUID roomId) {
        return rooms.participants(roomId, session);
    }

    @DeleteMapping("/{roomId}/membership")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal UUID session, @PathVariable UUID roomId) {
        rooms.leave(roomId, session);
    }

    @PostMapping("/{roomId}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@AuthenticationPrincipal UUID session, @PathVariable UUID roomId) {
        rooms.close(roomId, session);
    }
}
