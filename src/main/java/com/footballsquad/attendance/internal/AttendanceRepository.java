package com.footballsquad.attendance.internal;

import com.footballsquad.attendance.AttendanceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AttendanceRepository extends JpaRepository<AttendanceEntity, UUID>, AttendanceUpsertRepository {

    List<AttendanceEntity> findAllByMatchId(UUID matchId);

    long countByMatchIdAndStatus(UUID matchId, AttendanceStatus status);
}
