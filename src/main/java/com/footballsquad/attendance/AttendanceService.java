package com.footballsquad.attendance;

import com.footballsquad.attendance.internal.AttendanceEntity;
import com.footballsquad.attendance.internal.AttendanceRepository;
import com.footballsquad.attendance.internal.GuestEntity;
import com.footballsquad.attendance.internal.GuestRepository;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Service
public class AttendanceService {

    private static final String GUEST_UNIQUE_CONSTRAINT =
            "uq_guests_match_inviter_name_lower";
    private static final String LEGACY_GUEST_UNIQUE_CONSTRAINT =
            "uq_guests_match_inviter_name";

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

        assertAttendanceWritable(
                requireLockedMatchExists(command.matchId()),
                CannotVoteOnCancelledMatchException::new);

        Attendance attendance;
        try {
            attendance = attendanceRepository.upsert(
                    command.matchId(),
                    command.playerId(),
                    command.status()
            );
        } catch (DataIntegrityViolationException exception) {
            throw new AttendancePersistenceException(
                    "Failed to persist attendance vote for match: " + command.matchId(),
                    exception
            );
        }
        publishAfterCommit(() -> publisher.publishEvent(new AttendanceChangedEvent(
                attendance.id(),
                attendance.matchId(),
                attendance.playerId(),
                attendance.status()
        )));
        return attendance;
    }

    @Transactional
    public Guest addGuest(AddGuestCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        assertAttendanceWritable(
                requireLockedMatchExists(command.matchId()),
                CannotAddGuestToCancelledMatchException::new);

        var guest = new Guest(
                UUID.randomUUID(),
                command.matchId(),
                command.inviterPlayerId(),
                command.name()
        );
        try {
            guestRepository.saveAndFlush(GuestEntity.from(guest));
        } catch (DataIntegrityViolationException exception) {
            if (isDuplicateGuestViolation(exception)) {
                throw new DuplicateGuestException(
                        command.matchId(),
                        command.inviterPlayerId(),
                        guest.name()
                );
            }
            throw new AttendancePersistenceException(
                    "Failed to persist attendance guest for match: " + command.matchId()
                            + ", inviter: " + command.inviterPlayerId()
                            + ", name: " + guest.name(),
                    exception
            );
        }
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

        var guest = guestRepository.findById(guestId)
                .orElseThrow(() -> new GuestNotFoundException(guestId));
        var matchId = guest.getMatchId();
        var match = requireLockedMatchExists(matchId);
        assertAttendanceWritable(match, CannotRemoveGuestFromCancelledMatchException::new);
        int deleted;
        try {
            deleted = guestRepository.deleteByIdReturningCount(guestId);
        } catch (DataIntegrityViolationException exception) {
            throw new AttendancePersistenceException(
                    "Failed to remove guest for match: " + matchId,
                    exception
            );
        }
        if (deleted == 0) {
            throw new GuestNotFoundException(guestId);
        }
        publishAfterCommit(() -> publisher.publishEvent(new GuestRemovedEvent(guestId, matchId)));
    }

    @Transactional(readOnly = true)
    public List<Attendance> findByMatchId(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        requireMatchExists(matchId);
        return attendanceRepository.findAllByMatchId(matchId).stream()
                .map(AttendanceEntity::toDomain)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Guest> findGuestsByMatchId(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        requireMatchExists(matchId);
        return guestRepository.findAllByMatchId(matchId).stream()
                .map(GuestEntity::toDomain)
                .toList();
    }

    @Transactional(readOnly = true)
    public int countAttendees(UUID matchId) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        requireMatchExists(matchId);
        return Math.toIntExact(
                attendanceRepository.countByMatchIdAndStatus(matchId, AttendanceStatus.GOING)
                        + guestRepository.countByMatchId(matchId)
        );
    }

    private Match requireMatchExists(UUID matchId) {
        return matchService.findById(matchId)
                .orElseThrow(() -> new MatchNotFoundException(matchId));
    }

    private Match requireLockedMatchExists(UUID matchId) {
        return matchService.lockById(matchId)
                .orElseThrow(() -> new MatchNotFoundException(matchId));
    }

    /**
     * Only SCHEDULED matches are writable. CANCELLED matches use their
     * operation-specific exception for backward-compatible tests; any future
     * non-SCHEDULED status (for example FINISHED) is rejected via
     * {@link AttendanceNotWritableException}.
     */
    private void assertAttendanceWritable(
            Match match,
            Function<UUID, RuntimeException> cancelledFactory
    ) {
        if (match.status() == MatchStatus.CANCELLED) {
            throw cancelledFactory.apply(match.id());
        }
        if (match.status() != MatchStatus.SCHEDULED) {
            throw new AttendanceNotWritableException(match.id(), match.status());
        }
    }

    private static boolean isDuplicateGuestViolation(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraintViolation
                    && isGuestUniqueConstraintName(constraintViolation.getConstraintName())) {
                return true;
            }
        }
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())
                    && containsGuestConstraintName(sqlException.getMessage())) {
                return true;
            }
        }
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (containsGuestConstraintName(cause.getMessage())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isGuestUniqueConstraintName(String name) {
        if (name == null) {
            return false;
        }
        var normalized = name.toLowerCase(Locale.ROOT);
        return GUEST_UNIQUE_CONSTRAINT.equals(normalized)
                || LEGACY_GUEST_UNIQUE_CONSTRAINT.equals(normalized);
    }

    private static boolean containsGuestConstraintName(String message) {
        if (message == null) {
            return false;
        }
        var normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains(GUEST_UNIQUE_CONSTRAINT)
                || normalized.contains(LEGACY_GUEST_UNIQUE_CONSTRAINT);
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
