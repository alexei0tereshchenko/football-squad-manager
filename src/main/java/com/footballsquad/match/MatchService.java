package com.footballsquad.match;

import com.footballsquad.match.internal.MatchEntity;
import com.footballsquad.match.internal.MatchRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class MatchService {

    private final MatchRepository repository;
    private final ApplicationEventPublisher publisher;

    @PersistenceContext
    private EntityManager entityManager;

    public MatchService(MatchRepository repository, ApplicationEventPublisher publisher) {
        this.repository = repository;
        this.publisher = publisher;
    }

    @Transactional
    public Match create(CreateMatchCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var match = new Match(
                UUID.randomUUID(),
                command.scheduledAt(),
                command.location(),
                command.maxPlayers(),
                MatchStatus.SCHEDULED,
                null
        );
        repository.save(MatchEntity.from(match));
        publishAfterCommit(() -> publisher.publishEvent(new MatchCreatedEvent(
                match.id(),
                match.scheduledAt(),
                match.location()
        )));
        return match;
    }

    @Transactional
    public void cancel(UUID id, String reason) {
        var entity = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new MatchNotFoundException(id));
        var match = entity.toDomain();
        if (match.status() == MatchStatus.CANCELLED) {
            return;
        }
        var cancelled = match.cancel(reason);
        var updated = repository.transitionStatus(
                id,
                MatchStatus.SCHEDULED,
                MatchStatus.CANCELLED,
                cancelled.cancellationReason()
        );
        if (updated == 0) {
            reloadOrThrow(id, entity);
            return;
        }
        entity.applyFrom(cancelled);
        publishAfterCommit(() -> publisher.publishEvent(new MatchCancelledEvent(
                cancelled.id(),
                cancelled.cancellationReason()
        )));
    }

    private void reloadOrThrow(UUID id, MatchEntity entity) {
        if (entityManager != null) {
            try {
                entityManager.refresh(entity);
            } catch (EntityNotFoundException exception) {
                throw new MatchNotFoundException(id);
            }
            if (entity.getStatus() == MatchStatus.CANCELLED) {
                return;
            }
            throw new IllegalStateException(
                    "Match " + id + " could not be cancelled from status " + entity.getStatus());
        }
        var current = repository.findById(id);
        if (current.isEmpty()) {
            throw new MatchNotFoundException(id);
        }
        if (current.get().getStatus() == MatchStatus.CANCELLED) {
            return;
        }
        throw new IllegalStateException(
                "Match " + id + " could not be cancelled from status " + current.get().getStatus());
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

    /**
     * Loads the match with a pessimistic write lock (SELECT ... FOR UPDATE).
     * The lock is meaningful only inside the caller's active transaction; callers
     * must invoke this from a @Transactional boundary (as attendance write paths do).
     * If no transaction is active, the lock is released immediately after the statement.
     */
    @Transactional
    public Optional<Match> lockById(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        return repository.findByIdForUpdate(matchId).map(MatchEntity::toDomain);
    }

    @Transactional(readOnly = true)
    public Optional<Match> findById(UUID id) {
        return repository.findById(id).map(MatchEntity::toDomain);
    }
}
