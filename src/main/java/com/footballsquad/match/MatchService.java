package com.footballsquad.match;

import com.footballsquad.match.internal.MatchEntity;
import com.footballsquad.match.internal.MatchRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class MatchService {

    private final MatchRepository repository;
    private final ApplicationEventPublisher publisher;

    public MatchService(MatchRepository repository, ApplicationEventPublisher publisher) {
        this.repository = repository;
        this.publisher = publisher;
    }

    @Transactional
    public Match create(CreateMatchCommand command) {
        var match = new Match(
                UUID.randomUUID(),
                command.scheduledAt(),
                command.location(),
                command.maxPlayers(),
                MatchStatus.SCHEDULED,
                null
        );
        repository.save(MatchEntity.from(match));
        publisher.publishEvent(new MatchCreatedEvent(
                match.id(),
                match.scheduledAt(),
                match.location()
        ));
        return match;
    }

    @Transactional
    public void cancel(UUID id, String reason) {
        var match = repository.findById(id)
                .orElseThrow(() -> new MatchNotFoundException(id))
                .toDomain();
        if (match.status() == MatchStatus.CANCELLED) {
            return;
        }
        var cancelled = match.cancel(reason);
        repository.save(MatchEntity.from(cancelled));
        publisher.publishEvent(new MatchCancelledEvent(
                cancelled.id(),
                cancelled.cancellationReason()
        ));
    }

    @Transactional(readOnly = true)
    public Optional<Match> findById(UUID id) {
        return repository.findById(id).map(MatchEntity::toDomain);
    }
}
