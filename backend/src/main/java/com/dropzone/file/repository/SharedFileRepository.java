package com.dropzone.file.repository;

import com.dropzone.file.dto.FileRow;
import com.dropzone.file.entity.SharedFile;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SharedFileRepository extends JpaRepository<SharedFile, UUID> {
    Optional<SharedFile> findByUploaderIdAndRequestId(UUID membershipId, UUID requestId);

    @Query("""
            select new com.dropzone.file.dto.FileRow(
                f.id, f.roomId, u.id, u.displayName, f.filename, f.sizeBytes, f.contentType, f.createdAt)
            from SharedFile f join f.uploader u
            where f.roomId = :roomId and f.state = 'READY'
            and (:beforeTime is null or f.createdAt < :beforeTime
                or (f.createdAt = :beforeTime and f.id < :beforeId))
            order by f.createdAt desc, f.id desc
            """)
    List<FileRow> readyPage(UUID roomId, Instant beforeTime, UUID beforeId, Pageable page);

    Optional<SharedFile> findByRoomIdAndIdAndState(UUID roomId, UUID id, SharedFile.State state);
}
