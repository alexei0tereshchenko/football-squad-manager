package com.footballsquad.attendance.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GuestRepository extends JpaRepository<GuestEntity, UUID> {

    List<GuestEntity> findAllByMatchId(UUID matchId);

    long countByMatchId(UUID matchId);
}
