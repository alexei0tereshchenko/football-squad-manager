package com.footballsquad.attendance;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.attendance.internal.AttendanceRepository;
import com.footballsquad.attendance.internal.GuestEntity;
import com.footballsquad.attendance.internal.GuestRepository;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, AttendanceServiceTest.EventCollectorConfiguration.class})
class AttendanceServiceTest {

    @Autowired
    AttendanceService attendanceService;

    @Autowired
    MatchService matchService;

    @Autowired
    GuestRemovedEventCollector guestRemovedEvents;

    private UUID createMatch() {
        return matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
    }

    @Test
    void shouldRejectNullVoteCommand() {
        assertThatThrownBy(() -> attendanceService.vote(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("command must not be null");
    }

    @Test
    void shouldRejectNullAddGuestCommand() {
        assertThatThrownBy(() -> attendanceService.addGuest(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("command must not be null");
    }

    @Test
    void shouldRejectNullGuestIdForRemoval() {
        assertThatThrownBy(() -> attendanceService.removeGuest(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("guestId must not be null");
    }

    @Test
    void shouldVoteCreateAttendanceAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var command = new VoteCommand(matchId, playerId, AttendanceStatus.GOING);

        scenario.stimulate(() -> attendanceService.vote(command))
                .andWaitForEventOfType(AttendanceChangedEvent.class)
                .matching(event -> event.matchId().equals(matchId)
                        && event.playerId().equals(playerId)
                        && event.status() == AttendanceStatus.GOING)
                .toArrive();

        var attendances = attendanceService.findByMatchId(matchId);
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).matchId()).isEqualTo(matchId);
        assertThat(attendances.get(0).playerId()).isEqualTo(playerId);
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.GOING);
    }

    @Test
    void shouldPublishEventAndKeepOneRowWhenVotingSameStatusAgain(Scenario scenario) {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var command = new VoteCommand(matchId, playerId, AttendanceStatus.GOING);
        var first = attendanceService.vote(command);

        scenario.stimulate(() -> attendanceService.vote(command))
                .andWaitForEventOfType(AttendanceChangedEvent.class)
                .matching(event -> event.attendanceId().equals(first.id())
                        && event.matchId().equals(matchId)
                        && event.playerId().equals(playerId)
                        && event.status() == AttendanceStatus.GOING)
                .toArrive();

        var attendances = attendanceService.findByMatchId(matchId);
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).id()).isEqualTo(first.id());
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.GOING);
    }

    @Test
    void shouldChangeVoteFromGoingToNotGoingAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        var first = attendanceService.vote(new VoteCommand(matchId, playerId, AttendanceStatus.GOING));

        scenario.stimulate(() -> attendanceService.vote(
                        new VoteCommand(matchId, playerId, AttendanceStatus.NOT_GOING)))
                .andWaitForEventOfType(AttendanceChangedEvent.class)
                .matching(event -> event.attendanceId().equals(first.id())
                        && event.matchId().equals(matchId)
                        && event.playerId().equals(playerId)
                        && event.status() == AttendanceStatus.NOT_GOING)
                .toArrive();

        var attendances = attendanceService.findByMatchId(matchId);
        assertThat(attendances).hasSize(1);
        assertThat(attendances.get(0).id()).isEqualTo(first.id());
        assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.NOT_GOING);
    }

    @Test
    void shouldRejectVoteForUnknownMatch() {
        var command = new VoteCommand(UUID.randomUUID(), UUID.randomUUID(), AttendanceStatus.GOING);

        assertThatThrownBy(() -> attendanceService.vote(command))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldRejectVoteForCancelledMatch() {
        var matchId = createMatch();
        matchService.cancel(matchId, "not enough players");

        assertThatThrownBy(() -> attendanceService.vote(
                new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.GOING)))
                .isInstanceOf(CannotVoteOnCancelledMatchException.class)
                .hasMessage("Cannot vote on cancelled match: " + matchId);
    }

    @Test
    void shouldAddGuestAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var inviterPlayerId = UUID.randomUUID();
        var command = new AddGuestCommand(matchId, inviterPlayerId, "  Alex  ");

        scenario.stimulate(() -> attendanceService.addGuest(command))
                .andWaitForEventOfType(GuestAddedEvent.class)
                .matching(event -> event.matchId().equals(matchId)
                        && event.inviterPlayerId().equals(inviterPlayerId)
                        && event.name().equals("Alex"))
                .toArrive();

        var guests = attendanceService.findGuestsByMatchId(matchId);
        assertThat(guests).hasSize(1);
        assertThat(guests.get(0).matchId()).isEqualTo(matchId);
        assertThat(guests.get(0).inviterPlayerId()).isEqualTo(inviterPlayerId);
        assertThat(guests.get(0).name()).isEqualTo("Alex");
    }

    @Test
    void shouldRejectDuplicateGuestForSameMatchInviterAndName() {
        var matchId = createMatch();
        var inviterPlayerId = UUID.randomUUID();
        attendanceService.addGuest(new AddGuestCommand(matchId, inviterPlayerId, "Alex"));

        assertThatThrownBy(() -> attendanceService.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "  Alex  ")))
                .isInstanceOf(DuplicateGuestException.class)
                .hasMessage("Guest 'Alex' already added by inviter " + inviterPlayerId
                        + " for match " + matchId);

        assertThat(attendanceService.findGuestsByMatchId(matchId)).hasSize(1);
    }

    @Test
    void shouldRejectDuplicateGuestNameCaseInsensitivelyAndKeepOriginalDisplayName() {
        var matchId = createMatch();
        var inviterPlayerId = UUID.randomUUID();
        attendanceService.addGuest(new AddGuestCommand(matchId, inviterPlayerId, "Alex"));

        assertThatThrownBy(() -> attendanceService.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "  alex  ")))
                .isInstanceOf(DuplicateGuestException.class)
                .hasMessage("Guest 'alex' already added by inviter " + inviterPlayerId
                        + " for match " + matchId);

        var guests = attendanceService.findGuestsByMatchId(matchId);
        assertThat(guests).hasSize(1);
        assertThat(guests.get(0).name()).isEqualTo("Alex");
    }

    @Test
    void shouldAllowSameGuestNameForDifferentInviterAndDifferentNameForSameInviter() {
        var matchId = createMatch();
        var firstInviter = UUID.randomUUID();
        var secondInviter = UUID.randomUUID();
        attendanceService.addGuest(new AddGuestCommand(matchId, firstInviter, "Alex"));
        attendanceService.addGuest(new AddGuestCommand(matchId, secondInviter, "Alex"));
        assertThat(attendanceService.findGuestsByMatchId(matchId)).hasSize(2);

        var otherMatchId = createMatch();
        attendanceService.addGuest(new AddGuestCommand(otherMatchId, firstInviter, "Alex"));
        attendanceService.addGuest(new AddGuestCommand(otherMatchId, firstInviter, "Sam"));
        assertThat(attendanceService.findGuestsByMatchId(otherMatchId)).hasSize(2);
    }

    @Test
    void shouldRejectAllWritesForCancelledMatch() {
        var matchId = createMatch();
        var playerId = UUID.randomUUID();
        attendanceService.vote(new VoteCommand(matchId, playerId, AttendanceStatus.GOING));
        var guest = attendanceService.addGuest(
                new AddGuestCommand(matchId, playerId, "Alex"));
        matchService.cancel(matchId, "not enough players");

        assertThatThrownBy(() -> attendanceService.vote(
                new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.NOT_GOING)))
                .isInstanceOf(CannotVoteOnCancelledMatchException.class)
                .hasMessage("Cannot vote on cancelled match: " + matchId);
        assertThatThrownBy(() -> attendanceService.addGuest(
                new AddGuestCommand(matchId, playerId, "Sam")))
                .isInstanceOf(CannotAddGuestToCancelledMatchException.class)
                .hasMessage("Cannot add guest to cancelled match: " + matchId);
        assertThatThrownBy(() -> attendanceService.removeGuest(guest.id()))
                .isInstanceOf(CannotRemoveGuestFromCancelledMatchException.class)
                .hasMessage("Cannot remove guest from cancelled match: " + matchId);

        assertThat(attendanceService.findGuestsByMatchId(matchId)).hasSize(1);
    }

    @Test
    void shouldRejectAddGuestForUnknownMatch() {
        var command = new AddGuestCommand(UUID.randomUUID(), UUID.randomUUID(), "Alex");

        assertThatThrownBy(() -> attendanceService.addGuest(command))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldRejectAddGuestForCancelledMatch() {
        var matchId = createMatch();
        matchService.cancel(matchId, "not enough players");

        assertThatThrownBy(() -> attendanceService.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "Alex")))
                .isInstanceOf(CannotAddGuestToCancelledMatchException.class)
                .hasMessage("Cannot add guest to cancelled match: " + matchId);
    }

    @Test
    void shouldRejectAddGuestWithBlankName() {
        var matchId = createMatch();

        assertThatThrownBy(() -> attendanceService.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "   ")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRemoveGuestAndPublishEvent(Scenario scenario) {
        var matchId = createMatch();
        var guest = attendanceService.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "Alex"));

        scenario.stimulate(() -> attendanceService.removeGuest(guest.id()))
                .andWaitForEventOfType(GuestRemovedEvent.class)
                .matching(event -> event.guestId().equals(guest.id())
                        && event.matchId().equals(matchId))
                .toArrive();

        assertThat(attendanceService.findGuestsByMatchId(matchId)).isEmpty();
    }

    @Test
    void shouldRejectRemoveUnknownGuest() {
        var guestId = UUID.randomUUID();

        assertThatThrownBy(() -> attendanceService.removeGuest(guestId))
                .isInstanceOf(GuestNotFoundException.class)
                .hasMessage("Guest not found: " + guestId);
    }

    @Test
    void shouldPropagateMatchNotFoundWhenRemovingGuestForMissingMatch() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var guest = new Guest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Alex");
        when(guestRepository.findById(guest.id()))
                .thenReturn(Optional.of(GuestEntity.from(guest)));
        var failure = new MatchNotFoundException(guest.matchId());
        when(matchService.lockById(guest.matchId())).thenThrow(failure);

        assertThatThrownBy(() -> service.removeGuest(guest.id()))
                .isSameAs(failure);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldRejectRemoveGuestFromCancelledMatch() {
        var matchId = createMatch();
        var guest = attendanceService.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "Alex"));
        matchService.cancel(matchId, "not enough players");

        assertThatThrownBy(() -> attendanceService.removeGuest(guest.id()))
                .isInstanceOf(CannotRemoveGuestFromCancelledMatchException.class)
                .hasMessage("Cannot remove guest from cancelled match: " + matchId);

        assertThat(attendanceService.findGuestsByMatchId(matchId)).hasSize(1);
    }

    @Test
    void shouldRemoveGuestOnceUnderConcurrency() throws Exception {
        var matchId = createMatch();
        var guest = attendanceService.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "Alex"));
        guestRemovedEvents.clear();
        var bothReady = new CountDownLatch(2);
        int successes = 0;
        int notFound = 0;

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Void> removeTask = () -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for concurrent guest removals");
                }
                attendanceService.removeGuest(guest.id());
                return null;
            };
            var first = executor.submit(removeTask);
            var second = executor.submit(removeTask);

            for (var future : List.of(first, second)) {
                try {
                    future.get(10, TimeUnit.SECONDS);
                    successes++;
                } catch (ExecutionException exception) {
                    assertThat(exception.getCause())
                            .isInstanceOf(GuestNotFoundException.class)
                            .hasMessage("Guest not found: " + guest.id());
                    notFound++;
                }
            }
        }

        assertThat(successes).isEqualTo(1);
        assertThat(notFound).isEqualTo(1);

        var event = guestRemovedEvents.poll(5, TimeUnit.SECONDS);
        assertThat(event).isNotNull();
        assertThat(event.guestId()).isEqualTo(guest.id());
        assertThat(event.matchId()).isEqualTo(matchId);
        assertThat(guestRemovedEvents.poll(500, TimeUnit.MILLISECONDS)).isNull();
        assertThat(attendanceService.findGuestsByMatchId(matchId)).isEmpty();
    }

    @Test
    void shouldRejectNullMatchIdForFindAttendances() {
        assertThatThrownBy(() -> attendanceService.findByMatchId(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("matchId must not be null");
    }

    @Test
    void shouldRejectNullMatchIdForFindGuests() {
        assertThatThrownBy(() -> attendanceService.findGuestsByMatchId(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("matchId must not be null");
    }

    @Test
    void shouldRejectNullMatchIdForCountAttendees() {
        assertThatThrownBy(() -> attendanceService.countAttendees(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("matchId must not be null");
    }

    @Test
    void shouldRejectFindAttendancesForUnknownMatch() {
        var matchId = UUID.randomUUID();

        assertThatThrownBy(() -> attendanceService.findByMatchId(matchId))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldRejectFindGuestsForUnknownMatch() {
        var matchId = UUID.randomUUID();

        assertThatThrownBy(() -> attendanceService.findGuestsByMatchId(matchId))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldRejectCountAttendeesForUnknownMatch() {
        var matchId = UUID.randomUUID();

        assertThatThrownBy(() -> attendanceService.countAttendees(matchId))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldAllowReadsForCancelledMatch() {
        var matchId = createMatch();
        attendanceService.vote(new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.GOING));
        attendanceService.addGuest(new AddGuestCommand(matchId, UUID.randomUUID(), "Alex"));
        matchService.cancel(matchId, "not enough players");

        assertThat(attendanceService.findByMatchId(matchId)).hasSize(1);
        assertThat(attendanceService.findGuestsByMatchId(matchId))
                .hasSize(1)
                .extracting(Guest::name)
                .containsExactly("Alex");
        assertThat(attendanceService.countAttendees(matchId)).isEqualTo(2);
    }

    @Test
    void shouldFindAllAttendancesForMatch() {
        var matchId = createMatch();
        var otherMatchId = createMatch();
        var firstPlayerId = UUID.randomUUID();
        var secondPlayerId = UUID.randomUUID();
        attendanceService.vote(new VoteCommand(matchId, firstPlayerId, AttendanceStatus.GOING));
        attendanceService.vote(new VoteCommand(matchId, secondPlayerId, AttendanceStatus.NOT_GOING));
        attendanceService.vote(new VoteCommand(otherMatchId, firstPlayerId, AttendanceStatus.GOING));

        var attendances = attendanceService.findByMatchId(matchId);

        assertThat(attendances).hasSize(2);
        assertThat(attendances).extracting(Attendance::matchId).containsOnly(matchId);
        assertThat(attendances).extracting(Attendance::playerId)
                .containsExactlyInAnyOrder(firstPlayerId, secondPlayerId);
    }

    @Test
    void shouldFindAllGuestsForMatch() {
        var matchId = createMatch();
        var otherMatchId = createMatch();
        var firstInviter = UUID.randomUUID();
        var secondInviter = UUID.randomUUID();
        attendanceService.addGuest(new AddGuestCommand(matchId, firstInviter, "Alex"));
        attendanceService.addGuest(new AddGuestCommand(matchId, secondInviter, "Sam"));
        attendanceService.addGuest(new AddGuestCommand(otherMatchId, firstInviter, "Other"));

        var guests = attendanceService.findGuestsByMatchId(matchId);

        assertThat(guests).hasSize(2);
        assertThat(guests).extracting(Guest::matchId).containsOnly(matchId);
        assertThat(guests).extracting(Guest::name).containsExactlyInAnyOrder("Alex", "Sam");
    }

    @Test
    void shouldCountGoingAttendancesPlusGuests() {
        var matchId = createMatch();
        attendanceService.vote(new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.GOING));
        attendanceService.vote(new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.GOING));
        attendanceService.vote(new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.NOT_GOING));
        attendanceService.addGuest(new AddGuestCommand(matchId, UUID.randomUUID(), "Guest"));

        assertThat(attendanceService.countAttendees(matchId)).isEqualTo(3);
    }

    @Test
    void shouldTranslateVotePersistenceFailureToAttendancePersistenceException() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: null value in column \"player_id\" violates not-null constraint"));
        when(attendanceRepository.upsert(any(), any(), any())).thenThrow(failure);

        assertThatThrownBy(() -> service.vote(
                new VoteCommand(matchId, UUID.randomUUID(), AttendanceStatus.GOING)))
                .isInstanceOf(AttendancePersistenceException.class)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .hasMessage("Failed to persist attendance vote for match: " + matchId)
                .hasCause(failure);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldDetectDuplicateGuestFromConstraintViolationConstraintName() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        var inviterPlayerId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException(
                        "could not execute statement",
                        new SQLException("opaque database error"),
                        "uq_guests_match_inviter_name_lower"));
        when(guestRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "Alex")))
                .isInstanceOf(DuplicateGuestException.class)
                .hasMessage("Guest 'Alex' already added by inviter " + inviterPlayerId
                        + " for match " + matchId);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldDetectDuplicateGuestFromLegacyConstraintName() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        var inviterPlayerId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException(
                        "ERROR: duplicate key value violates unique constraint "
                                + "\"uq_guests_match_inviter_name\"",
                        "23505"));
        when(guestRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "Alex")))
                .isInstanceOf(DuplicateGuestException.class);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldDetectDuplicateGuestFromSqlStateUniqueViolation() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        var inviterPlayerId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException(
                        "ERROR: duplicate key value violates unique constraint "
                                + "\"uq_guests_match_inviter_name_lower\"",
                        "23505"));
        when(guestRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "Alex")))
                .isInstanceOf(DuplicateGuestException.class);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldFallBackToGenericPersistenceErrorForUnrecognizedUniqueViolation() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        var inviterPlayerId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException("duplicate key value violates unique constraint", "23505"));
        when(guestRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "Alex")))
                .isInstanceOf(AttendancePersistenceException.class)
                .isNotInstanceOf(DuplicateGuestException.class)
                .hasMessage("Failed to persist attendance guest for match: " + matchId
                        + ", inviter: " + inviterPlayerId
                        + ", name: Alex")
                .hasCause(failure);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldNotTreatUnrelatedConstraintViolationAsDuplicateGuest() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException(
                        "could not execute statement",
                        new SQLException("opaque database error"),
                        "uq_some_other_constraint"));
        when(guestRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "Alex")))
                .isInstanceOf(AttendancePersistenceException.class)
                .hasMessageContaining("Failed to persist attendance guest for match: " + matchId);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldTranslateAddGuestPersistenceFailureToAttendancePersistenceException() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        var inviterPlayerId = UUID.randomUUID();
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: null value in column \"name\" violates not-null constraint"));
        when(guestRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addGuest(
                new AddGuestCommand(matchId, inviterPlayerId, "Alex")))
                .isInstanceOf(AttendancePersistenceException.class)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(DuplicateGuestException.class)
                .hasMessage("Failed to persist attendance guest for match: " + matchId
                        + ", inviter: " + inviterPlayerId
                        + ", name: Alex")
                .hasCause(failure);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldTranslateRemoveGuestPersistenceFailureToAttendancePersistenceException() {
        var attendanceRepository = mock(AttendanceRepository.class);
        var guestRepository = mock(GuestRepository.class);
        var matchService = mock(MatchService.class);
        var publisher = mock(ApplicationEventPublisher.class);
        var service = new AttendanceService(
                attendanceRepository, guestRepository, matchService, publisher);
        var matchId = UUID.randomUUID();
        var guest = new Guest(UUID.randomUUID(), matchId, UUID.randomUUID(), "Alex");
        when(guestRepository.findById(guest.id()))
                .thenReturn(Optional.of(GuestEntity.from(guest)));
        when(matchService.lockById(matchId)).thenReturn(Optional.of(scheduledMatch(matchId)));
        var failure = new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: integrity constraint violation"));
        when(guestRepository.deleteByIdReturningCount(guest.id())).thenThrow(failure);

        assertThatThrownBy(() -> service.removeGuest(guest.id()))
                .isInstanceOf(AttendancePersistenceException.class)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .hasMessage("Failed to remove guest for match: " + matchId)
                .hasCause(failure);
        verifyNoInteractions(publisher);
    }

    private static Match scheduledMatch(UUID matchId) {
        return new Match(
                matchId,
                LocalDateTime.now().plusDays(1),
                "Pitch 1",
                10,
                MatchStatus.SCHEDULED,
                null
        );
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {

        @Bean
        GuestRemovedEventCollector guestRemovedEventCollector() {
            return new GuestRemovedEventCollector();
        }
    }

    public static class GuestRemovedEventCollector {

        private final BlockingQueue<GuestRemovedEvent> events = new LinkedBlockingQueue<>();

        @ApplicationModuleListener
        public void onGuestRemoved(GuestRemovedEvent event) {
            events.offer(event);
        }

        public void clear() {
            events.clear();
        }

        public GuestRemovedEvent poll(long timeout, TimeUnit unit) throws InterruptedException {
            return events.poll(timeout, unit);
        }
    }
}
