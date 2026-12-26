package com.footballsquad.attendance.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceRepository extends JpaRepository<AttendanceEntity, UUID>, AttendanceUpsertRepository {

    Optional<AttendanceEntity> findByMatchIdAndPlayerId(UUID matchId, UUID playerId);

    List<AttendanceEntity> findAllByMatchId(UUID matchId);
}
