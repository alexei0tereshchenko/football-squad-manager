package com.footballsquad.match.internal;

import com.footballsquad.match.MatchStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface MatchRepository extends JpaRepository<MatchEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from MatchEntity m where m.id = :id")
    Optional<MatchEntity> findByIdForUpdate(@Param("id") UUID id);

    @Modifying(clearAutomatically = false, flushAutomatically = true)
    @Query("update MatchEntity e set e.status = :target, e.cancellationReason = :reason "
            + "where e.id = :id and e.status = :expected")
    int transitionStatus(@Param("id") UUID id,
                         @Param("expected") MatchStatus expected,
                         @Param("target") MatchStatus target,
                         @Param("reason") String reason);
}
