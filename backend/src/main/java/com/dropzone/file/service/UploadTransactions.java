package com.dropzone.file.service;

import com.dropzone.file.dto.FileRow;
import com.dropzone.file.entity.SharedFile;
import com.dropzone.file.entity.StorageReservation;
import com.dropzone.file.repository.SharedFileRepository;
import com.dropzone.file.repository.StorageReservationRepository;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.room.entity.Room;
import com.dropzone.room.service.RoomAccess;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class UploadTransactions {
    private final RoomAccess access;
    private final SharedFileRepository files;
    private final StorageReservationRepository reservations;

    public UploadTransactions(RoomAccess access, SharedFileRepository files,
                              StorageReservationRepository reservations) {
        this.access = access;
        this.files = files;
        this.reservations = reservations;
    }

    public List<FileRow> readyPage(MemberScope scope, Instant beforeTime, UUID beforeId, int limit) {
        if ((beforeTime == null) != (beforeId == null) || limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Invalid file page");
        }
        RoomAccess.LockedMember actor = access.lockMember(scope);
        List<FileRow> page = files.readyPage(scope.roomId(), beforeTime, beforeId, PageRequest.of(0, limit));
        actor.checkedTime();
        return page;
    }

    public UUID reserve(MemberScope scope, UUID requestId, String filename, long size, String contentType) {
        RoomAccess.LockedMember actor = access.lockMember(scope);
        SharedFile existing = files.findByUploaderIdAndRequestId(scope.membershipId(), requestId).orElse(null);
        if (existing != null) {
            if (existing.getSizeBytes() != size || !existing.getFilename().equals(filename)
                    || !existing.getContentType().equals(contentType)) {
                throw new IllegalArgumentException("Upload request ID conflict");
            }
            return existing.getId();
        }
        actor.room().reserve(size);
        SharedFile file = files.save(new SharedFile(actor.member(), requestId, filename, size,
                contentType, actor.checkedTime()));
        reservations.save(new StorageReservation(file, actor.room().getExpiresAt()));
        return file.getId();
    }

    public void complete(MemberScope scope, UUID fileId, long observedSize, byte[] checksum) {
        RoomAccess.LockedMember actor = access.lockMember(scope);
        StorageReservation hold = lockHold(scope.roomId(), fileId);
        Instant now = actor.checkedTime();
        if (!hold.getFile().getUploader().getId().equals(scope.membershipId())) {
            throw new IllegalStateException("Different uploader");
        }
        if (hold.getState() == StorageReservation.State.CONSUMED) {
            if (observedSize != hold.getReservedBytes() || !Arrays.equals(hold.getFile().getChecksum(), checksum)) {
                throw new IllegalArgumentException("Conflicting completion");
            }
            return;
        }
        hold.consume(now, observedSize, checksum);
        actor.room().commitBytes(hold.getReservedBytes());
    }

    /** Internal compensation, including after room expiry. No object I/O in this transaction. */
    public boolean beginRelease(UUID roomId, UUID fileId) {
        access.lockRoom(roomId);
        StorageReservation hold = lockHold(roomId, fileId);
        hold.beginRelease();
        return hold.getState() == StorageReservation.State.RELEASING;
    }

    /** Called only after a compensating worker has verified object absence. */
    public void releaseAfterDeletion(UUID roomId, UUID fileId) {
        Room room = access.lockRoom(roomId);
        StorageReservation hold = lockHold(roomId, fileId);
        if (hold.finishRelease()) {
            room.release(hold.getReservedBytes());
        }
    }

    private StorageReservation lockHold(UUID roomId, UUID fileId) {
        return reservations.findByRoomIdAndFileId(roomId, fileId).orElseThrow();
    }
}
