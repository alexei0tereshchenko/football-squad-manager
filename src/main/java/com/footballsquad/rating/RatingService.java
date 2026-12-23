package com.footballsquad.rating;

import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.rating.internal.RatingEntity;
import com.footballsquad.rating.internal.RatingRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class RatingService {

    private final RatingRepository repository;
    private final MatchService matchService;
    private final ApplicationEventPublisher publisher;

    public RatingService(
            RatingRepository repository,
            MatchService matchService,
            ApplicationEventPublisher publisher
    ) {
        this.repository = repository;
        this.matchService = matchService;
        this.publisher = publisher;
    }

    @Transactional
    public Rating submit(CreateRatingCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        var match = matchService.findById(command.matchId())
                .orElseThrow(() -> new MatchNotFoundException(command.matchId()));
        if (match.status() == MatchStatus.CANCELLED) {
            throw new CannotRateCancelledMatchException(command.matchId());
        }

        var existing = repository.findByMatchIdAndPlayerIdAndRaterId(
                command.matchId(),
                command.playerId(),
                command.raterId()
        );

        if (existing.isPresent()) {
            var entity = existing.get();
            var updated = new Rating(
                    entity.getId(),
                    command.matchId(),
                    command.playerId(),
                    command.raterId(),
                    command.finishing(),
                    command.attackProgression(),
                    command.defending(),
                    command.goalkeeping(),
                    command.comment()
            );
            entity.applyFrom(updated);
            publishAfterCommit(() -> publisher.publishEvent(new RatingUpdatedEvent(
                    updated.id(),
                    updated.matchId(),
                    updated.playerId(),
                    updated.raterId(),
                    updated.finishing(),
                    updated.attackProgression(),
                    updated.defending(),
                    updated.goalkeeping()
            )));
            return updated;
        }

        var rating = new Rating(
                UUID.randomUUID(),
                command.matchId(),
                command.playerId(),
                command.raterId(),
                command.finishing(),
                command.attackProgression(),
                command.defending(),
                command.goalkeeping(),
                command.comment()
        );
        var upserted = repository.upsert(rating);
        var persisted = new Rating(
                upserted.id(),
                rating.matchId(),
                rating.playerId(),
                rating.raterId(),
                rating.finishing(),
                rating.attackProgression(),
                rating.defending(),
                rating.goalkeeping(),
                rating.comment()
        );
        if (upserted.inserted()) {
            publishAfterCommit(() -> publisher.publishEvent(new RatingSubmittedEvent(
                    persisted.id(),
                    persisted.matchId(),
                    persisted.playerId(),
                    persisted.raterId(),
                    persisted.finishing(),
                    persisted.attackProgression(),
                    persisted.defending(),
                    persisted.goalkeeping()
            )));
        } else {
            publishAfterCommit(() -> publisher.publishEvent(new RatingUpdatedEvent(
                    persisted.id(),
                    persisted.matchId(),
                    persisted.playerId(),
                    persisted.raterId(),
                    persisted.finishing(),
                    persisted.attackProgression(),
                    persisted.defending(),
                    persisted.goalkeeping()
            )));
        }
        return persisted;
    }

    @Transactional(readOnly = true)
    public List<Rating> findByMatchId(UUID matchId) {
        return repository.findAllByMatchId(matchId).stream()
                .map(RatingEntity::toDomain)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Rating> findByPlayerId(UUID playerId) {
        return repository.findAllByPlayerId(playerId).stream()
                .map(RatingEntity::toDomain)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<Double> averageOutfieldForPlayer(UUID playerId) {
        var average = repository.findAllByPlayerId(playerId).stream()
                .map(RatingEntity::toDomain)
                .filter(Rating::isOutfield)
                .flatMap(rating -> Stream.of(
                        rating.finishing(),
                        rating.attackProgression(),
                        rating.defending()
                ))
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .average();
        return average.isPresent() ? Optional.of(average.getAsDouble()) : Optional.empty();
    }

    @Transactional(readOnly = true)
    public Optional<Double> averageGoalkeepingForPlayer(UUID playerId) {
        var average = repository.findAllByPlayerId(playerId).stream()
                .map(RatingEntity::toDomain)
                .filter(Rating::isGoalkeeping)
                .map(Rating::goalkeeping)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .average();
        return average.isPresent() ? Optional.of(average.getAsDouble()) : Optional.empty();
    }

    private void publishAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
