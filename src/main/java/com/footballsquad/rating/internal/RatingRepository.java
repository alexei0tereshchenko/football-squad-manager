package com.footballsquad.rating.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RatingRepository extends JpaRepository<RatingEntity, UUID>, RatingUpsertRepository {

    Optional<RatingEntity> findByMatchIdAndPlayerIdAndRaterId(UUID matchId, UUID playerId, UUID raterId);

    List<RatingEntity> findAllByMatchId(UUID matchId);

    List<RatingEntity> findAllByPlayerId(UUID playerId);

    List<RatingEntity> findAllByPlayerIdIn(Collection<UUID> playerIds);
}
