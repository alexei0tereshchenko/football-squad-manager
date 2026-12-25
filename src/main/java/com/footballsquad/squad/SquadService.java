package com.footballsquad.squad;

import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.rating.RatingService;
import com.footballsquad.squad.internal.SquadEntity;
import com.footballsquad.squad.internal.SquadRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashMap;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class SquadService {

    private static final String MATCH_UNIQUE_CONSTRAINT = "uq_squads_match_id";
    private static final double DEFAULT_RATING = 5.0;

    private final SquadRepository repository;
    private final MatchService matchService;
    private final RatingService ratingService;
    private final ApplicationEventPublisher publisher;

    public SquadService(
            SquadRepository repository,
            MatchService matchService,
            RatingService ratingService,
            ApplicationEventPublisher publisher
    ) {
        this.repository = repository;
        this.matchService = matchService;
        this.ratingService = ratingService;
        this.publisher = publisher;
    }

    @Transactional
    public Squad create(CreateSquadCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        var match = matchService.findById(command.matchId())
                .orElseThrow(() -> new MatchNotFoundException(command.matchId()));
        // NOTE: There is a TOCTOU window between this status check and the insert below.
        // A concurrent MatchService.cancel on the same match may commit in between, leaving
        // a squad attached to a cancelled match. Accepting this risk at the current scale;
        // revisit if squads become a hard invariant of matches.
        if (match.status() == MatchStatus.CANCELLED) {
            throw new CannotCreateSquadForCancelledMatchException(command.matchId());
        }
        if (repository.existsByMatchId(command.matchId())) {
            throw new SquadAlreadyExistsException(command.matchId());
        }
        if (match.maxPlayers() != null && command.playerIds().size() > match.maxPlayers()) {
            throw new SquadExceedsMatchCapacityException(
                    command.matchId(),
                    match.maxPlayers(),
                    command.playerIds().size()
            );
        }

        var outfieldAverages = ratingService.averageOutfieldByPlayers(command.playerIds());
        var goalkeepingAverages = ratingService.averageGoalkeepingByPlayers(command.playerIds());
        var ratings = new HashMap<UUID, Double>();
        for (var playerId : command.playerIds()) {
            var rating = Optional.ofNullable(outfieldAverages.get(playerId))
                    .or(() -> Optional.ofNullable(goalkeepingAverages.get(playerId)))
                    .orElse(DEFAULT_RATING);
            ratings.put(playerId, rating);
        }

        var balance = TeamBalancer.balance(command.playerIds(), ratings);
        var squad = new Squad(
                UUID.randomUUID(),
                command.matchId(),
                balance.teamA(),
                balance.teamB()
        );

        try {
            repository.saveAndFlush(SquadEntity.from(squad));
        } catch (DataIntegrityViolationException exception) {
            if (isMatchUniqueViolation(exception)) {
                throw new SquadAlreadyExistsException(command.matchId());
            }
            throw new SquadPersistenceException(
                    "Failed to persist squad for match: " + command.matchId(),
                    exception
            );
        }

        publishAfterCommit(() -> publisher.publishEvent(new SquadCreatedEvent(
                squad.id(),
                squad.matchId(),
                squad.teamA(),
                squad.teamB()
        )));
        return squad;
    }

    @Transactional(readOnly = true)
    public Optional<Squad> findByMatchId(UUID matchId) {
        return repository.findByMatchId(matchId)
                .map(SquadEntity::toDomain);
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

    private static boolean isMatchUniqueViolation(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            var message = cause.getMessage();
            if (message != null
                    && message.toLowerCase(Locale.ROOT).contains(MATCH_UNIQUE_CONSTRAINT)) {
                return true;
            }
        }
        return false;
    }
}
