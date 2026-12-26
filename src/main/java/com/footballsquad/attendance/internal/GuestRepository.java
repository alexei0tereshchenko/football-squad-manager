package com.footballsquad.attendance.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface GuestRepository extends JpaRepository<GuestEntity, UUID> {

    List<GuestEntity> findAllByMatchId(UUID matchId);

    long countByMatchId(UUID matchId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from GuestEntity g where g.id = :id")
    int deleteByIdReturningCount(@Param("id") UUID id);
}
