package com.dropzone.room.service;

import com.dropzone.common.DomainFailure;
import com.dropzone.room.dto.RoomApi;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdmissionServiceTest {
    @Test
    void generatedNamesAndInvitationAlphabet() {
        RoomNames generator = new RoomNames();
        for (int i = 0; i < 100; i++) {
            assertThat(generator.invitation()).matches("[A-Z]{5}");
            assertThat(generator.displayName()).isNotBlank().hasSizeLessThanOrEqualTo(64);
        }
    }

    @Test
    void validatesBeforeDoingCaseConversion() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(new RoomApi.Join(" abCdE "))).isEmpty();
            for (String invalid : new String[]{null, "", "a bcd", "abßde", "ＡBCDE", "ABCDE1", "12345"}) {
                assertThat(validator.validate(new RoomApi.Join(invalid))).isNotEmpty();
            }
        }
    }

    @Test
    void collisionExhaustionIsBoundedAndUnrelatedFailuresAreNotRetried() {
        var rooms = mock(RoomService.class);
        var admissions = new AdmissionService(rooms, new RoomNames());
        UUID session = UUID.randomUUID();
        var duplicate = new DataIntegrityViolationException("duplicate",
                new SQLException("Duplicate entry for key 'rooms.uq_room_code'", "23000", 1062));
        when(rooms.create(eq(session), eq(60), anyString(), anyString())).thenThrow(duplicate);
        assertThatThrownBy(() -> admissions.create(session, 60)).isInstanceOf(DomainFailure.class)
                .hasMessage("UNAVAILABLE");
        verify(rooms, times(8)).create(eq(session), eq(60), anyString(), anyString());
        var unexpected = new DataIntegrityViolationException("another error");
        when(rooms.join(eq(session), eq("ABCDE"), anyString())).thenThrow(unexpected);
        assertThatThrownBy(() -> admissions.join(session, "abcde")).isSameAs(unexpected);
        verify(rooms).join(eq(session), eq("ABCDE"), anyString());
    }
}
