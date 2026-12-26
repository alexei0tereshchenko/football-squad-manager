package com.footballsquad.attendance;

import com.footballsquad.attendance.internal.AttendanceEntity;
import com.footballsquad.attendance.internal.AttendanceRepository;
import com.footballsquad.attendance.internal.GuestEntity;
import com.footballsquad.attendance.internal.GuestRepository;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Service
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final GuestRepository guestRepository;
    private final MatchService matchService;
    private final ApplicationEventPublisher publisher;

    public AttendanceService(
            AttendanceRepository attendanceRepository,
            GuestRepository guestRepository,
            MatchService matchService,
            ApplicationEventPublisher publisher
    ) {
        this.attendanceRepository = attendanceRepository;
        this.guestRepository = guestRepository;
        this.matchService = matchService;
        this.publisher = publisher;
    }

    @Transactional
    public Attendance vote(VoteCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        requireOpenMatch(command.matchId(), CannotVoteOnCancelledMatchException::new);

        var existing = attendanceRepository.findByMatchIdAndPlayerId(
                command.matchId(),
                command.playerId()
        );

        Attendance result;
        if (existing.isPresent()) {
            var entity = existing.get();
            entity.setStatus(command.status());
            attendanceRepository.saveAndFlush(entity);
            result = new Attendance(
                    entity.getId(),
                    command.matchId(),
                    command.playerId(),
                    command.status()
            );
        } else {
            var attendance = new Attendance(
                    UUID.randomUUID(),
                    command.matchId(),
                    command.playerId(),
                    command.status()
            );
            result = attendanceRepository.upsert(attendance);
        }

        publishAfterCommit(() -> publisher.publishEvent(new AttendanceChangedEvent(
                result.id(),
                result.matchId(),
                result.playerId(),
                result.status()
        )));
        return result;
    }

    @Transactional
    public Guest addGuest(AddGuestCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        requireOpenMatch(command.matchId(), CannotAddGuestToCancelledMatchException::new);

        var guest = new Guest(
                UUID.randomUUID(),
                command.matchId(),
                command.inviterPlayerId(),
                command.name()
        );
        guestRepository.saveAndFlush(GuestEntity.from(guest));
        publishAfterCommit(() -> publisher.publishEvent(new GuestAddedEvent(
                guest.id(),
                guest.matchId(),
                guest.inviterPlayerId(),
                guest.name()
        )));
        return guest;
    }

    @Transactional
    public void removeGuest(UUID guestId) {
        Objects.requireNonNull(guestId, "guestId must not be null");

        var entity = guestRepository.findById(guestId)
                .orElseThrow(() -> new GuestNotFoundException(guestId));
        var matchId = entity.getMatchId();
        guestRepository.deleteById(guestId);
        guestRepository.flush();
        publishAfterCommit(() -> publisher.publishEvent(new GuestRemovedEvent(guestId, matchId)));
    }

    @Transactional(readOnly = true)
    public List<Attendance> findByMatchId(UUID matchId) {
        return attendanceRepository.findAllByMatchId(matchId).stream()
                .map(AttendanceEntity::toDomain)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Guest> findGuestsByMatchId(UUID matchId) {
        return guestRepository.findAllByMatchId(matchId).stream()
                .map(GuestEntity::toDomain)
                .toList();
    }

    @Transactional(readOnly = true)
    public int countAttendees(UUID matchId) {
        var going = attendanceRepository.findAllByMatchId(matchId).stream()
                .filter(entity -> entity.getStatus() == AttendanceStatus.GOING)
                .count();
        var guests = guestRepository.findAllByMatchId(matchId).size();
        return Math.toIntExact(going + guests);
    }

    private void requireOpenMatch(UUID matchId, Function<UUID, RuntimeException> cancelledFactory) {
        var match = matchService.findById(matchId)
                .orElseThrow(() -> new MatchNotFoundException(matchId));
        if (match.status() == MatchStatus.CANCELLED) {
            throw cancelledFactory.apply(matchId);
        }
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
