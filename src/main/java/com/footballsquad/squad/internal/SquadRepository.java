package com.footballsquad.squad.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SquadRepository extends JpaRepository<SquadEntity, UUID> {

    Optional<SquadEntity> findByMatchId(UUID matchId);

    boolean existsByMatchId(UUID matchId);
}
