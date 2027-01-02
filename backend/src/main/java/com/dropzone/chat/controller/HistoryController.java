package com.dropzone.chat.controller;

import com.dropzone.chat.dto.ChatApi.History;
import com.dropzone.chat.service.MessageTransactions;
import com.dropzone.common.api.ApiError.Problem;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
public class HistoryController {
    private final MessageTransactions messages;

    public HistoryController(MessageTransactions messages) {
        this.messages = messages;
    }

    @GetMapping("/api/v1/rooms/{roomId}/messages")
    public ResponseEntity<?> history(@AuthenticationPrincipal UUID session, @PathVariable UUID roomId,
                                     @RequestParam Map<String, String> params) {
        try {
            long after = Long.parseLong(params.getOrDefault("afterSeq", "0"));
            Long through = params.containsKey("throughSeq") ? Long.valueOf(params.get("throughSeq")) : null;
            int limit = Integer.parseInt(params.getOrDefault("limit", "50"));
            History page = messages.page(roomId, session, after, through, limit);
            return ResponseEntity.ok(page);
        } catch (IllegalArgumentException invalid) {
            return Problem.INVALID.response();
        }
    }
}
