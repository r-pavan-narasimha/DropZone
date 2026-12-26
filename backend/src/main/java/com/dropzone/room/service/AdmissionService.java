package com.dropzone.room.service;

import com.dropzone.common.DomainFailure;
import com.dropzone.room.dto.RoomApi.RoomView;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class AdmissionService {
    private static final int MAX_ATTEMPTS = 8;
    private final RoomService rooms;
    private final RoomNames names;

    public AdmissionService(RoomService rooms, RoomNames names) {
        this.rooms = rooms;
        this.names = names;
    }

    public RoomView create(UUID session, int lifetimeMinutes) {
        return retryCollision(() -> rooms.create(session, lifetimeMinutes, names.invitation(), names.displayName()));
    }

    public RoomView join(UUID session, String invitation) {
        String code = invitation.toUpperCase(Locale.ROOT);
        try {
            return retryCollision(() -> rooms.join(session, code, names.displayName()));
        } catch (DomainFailure failure) {
            if (failure.reason() == DomainFailure.Reason.EXPIRED) {
                throw new DomainFailure(DomainFailure.Reason.MISSING);
            }
            throw failure;
        }
    }

    // Keep the loop outside RoomService so a failed insert rolls back before the next attempt.
    private RoomView retryCollision(Supplier<RoomView> attempt) {
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            try {
                return attempt.get();
            } catch (DataIntegrityViolationException conflict) {
                if (!(conflict.getMostSpecificCause() instanceof SQLException sql)
                        || sql.getErrorCode() != 1062
                        || !(sql.getMessage().contains("uq_room_code") || sql.getMessage().contains("uq_room_name"))) {
                    throw conflict;
                }
            }
        }
        throw new DomainFailure(DomainFailure.Reason.UNAVAILABLE);
    }
}
