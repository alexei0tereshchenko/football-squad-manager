package com.footballsquad.attendance;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, AttendanceConcurrencyTest.EventCollectorConfiguration.class})
class AttendanceConcurrencyTest {

    @Autowired
    AttendanceService attendanceService;

    @Autowired
    MatchService matchService;

    @Autowired
    AttendanceEventCollector eventCollector;

    @Test
    void shouldHandleConcurrentVotesForSameMatchAndPlayer() throws Exception {
        eventCollector.clear();
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var playerId = UUID.randomUUID();
        var bothReady = new CountDownLatch(2);
        var results = new ArrayList<Attendance>();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(voteTask(
                    matchId, playerId, AttendanceStatus.GOING, bothReady));
            var second = executor.submit(voteTask(
                    matchId, playerId, AttendanceStatus.NOT_GOING, bothReady));

            assertThatCode(() -> {
                results.add(first.get(10, TimeUnit.SECONDS));
                results.add(second.get(10, TimeUnit.SECONDS));
            }).doesNotThrowAnyException();
        }

        var attendances = attendanceService.findByMatchId(matchId);
        assertThat(attendances).hasSize(1);
        var persisted = attendances.get(0);
        assertThat(results).allSatisfy(attendance -> {
            assertThat(attendance.id()).isEqualTo(persisted.id());
            assertThat(attendance.matchId()).isEqualTo(matchId);
            assertThat(attendance.playerId()).isEqualTo(playerId);
            assertThat(attendance.status()).isIn(AttendanceStatus.GOING, AttendanceStatus.NOT_GOING);
        });

        var events = awaitEvents(2);
        assertThat(events).hasSize(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.attendanceId()).isEqualTo(persisted.id());
            assertThat(event.matchId()).isEqualTo(matchId);
            assertThat(event.playerId()).isEqualTo(playerId);
            assertThat(event.status()).isIn(AttendanceStatus.GOING, AttendanceStatus.NOT_GOING);
        });
    }

    @Test
    void shouldSerializeVoteAndCancelWithoutVotingOnCancelledMatch() throws Exception {
        // With PESSIMISTIC_WRITE on the match row, vote and cancel serialize per match.
        // The outcome depends on who acquires the lock first; the invariant is that no
        // vote lands on an already-cancelled match.
        eventCollector.clear();
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var playerId = UUID.randomUUID();
        var bothReady = new CountDownLatch(2);

        Attendance voteResult = null;
        Throwable voteFailure = null;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var vote = executor.submit(() -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for vote and cancel");
                }
                return attendanceService.vote(
                        new VoteCommand(matchId, playerId, AttendanceStatus.GOING));
            });
            var cancel = executor.submit(() -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for vote and cancel");
                }
                matchService.cancel(matchId, "reason");
                return null;
            });

            try {
                voteResult = vote.get(10, TimeUnit.SECONDS);
            } catch (ExecutionException exception) {
                voteFailure = exception.getCause();
            }
            assertThatCode(() -> cancel.get(10, TimeUnit.SECONDS))
                    .doesNotThrowAnyException();
        }

        var match = matchService.findById(matchId).orElseThrow();
        assertThat(match.status()).isEqualTo(MatchStatus.CANCELLED);

        if (voteFailure != null) {
            assertThat(voteFailure)
                    .isInstanceOf(CannotVoteOnCancelledMatchException.class)
                    .hasMessage("Cannot vote on cancelled match: " + matchId);
            assertThat(attendanceService.findByMatchId(matchId)).isEmpty();
        } else {
            assertThat(voteResult).isNotNull();
            var attendances = attendanceService.findByMatchId(matchId);
            assertThat(attendances).hasSize(1);
            assertThat(attendances.get(0).id()).isEqualTo(voteResult.id());
            assertThat(attendances.get(0).status()).isEqualTo(AttendanceStatus.GOING);
            var event = eventCollector.poll(5, TimeUnit.SECONDS);
            assertThat(event).isNotNull();
            assertThat(event.attendanceId()).isEqualTo(voteResult.id());
            assertThat(event.matchId()).isEqualTo(matchId);
            assertThat(event.playerId()).isEqualTo(playerId);
            assertThat(event.status()).isEqualTo(AttendanceStatus.GOING);
        }
    }

    @Test
    void shouldSerializeAddGuestAndCancelWithoutLeakingPersistenceExceptions() throws Exception {
        // Both operations lock the match row, so cancellation and guest addition serialize.
        // If addGuest wins it commits before cancellation and remains readable; if cancel
        // wins, addGuest rejects the cancelled match and persists nothing.
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var inviterPlayerId = UUID.randomUUID();
        var command = new AddGuestCommand(matchId, inviterPlayerId, "Alex");
        var bothReady = new CountDownLatch(2);

        Guest guestResult = null;
        Throwable addGuestFailure = null;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var addGuest = executor.submit(() -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for addGuest and cancel");
                }
                return attendanceService.addGuest(command);
            });
            var cancel = executor.submit(() -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for addGuest and cancel");
                }
                matchService.cancel(matchId, "reason");
                return null;
            });

            try {
                guestResult = addGuest.get(10, TimeUnit.SECONDS);
            } catch (ExecutionException exception) {
                addGuestFailure = exception.getCause();
            }
            assertThatCode(() -> cancel.get(10, TimeUnit.SECONDS))
                    .doesNotThrowAnyException();
        }

        var match = matchService.findById(matchId).orElseThrow();
        assertThat(match.status()).isEqualTo(MatchStatus.CANCELLED);
        var guests = attendanceService.findGuestsByMatchId(matchId);

        if (addGuestFailure != null) {
            assertThat(addGuestFailure)
                    .isInstanceOf(CannotAddGuestToCancelledMatchException.class)
                    .hasMessage("Cannot add guest to cancelled match: " + matchId)
                    .isNotInstanceOf(DataIntegrityViolationException.class)
                    .isNotInstanceOf(AttendancePersistenceException.class);
            assertThat(guests).isEmpty();
        } else {
            assertThat(guestResult).isNotNull();
            assertThat(guests).hasSize(1);
            var persisted = guests.get(0);
            assertThat(persisted.id()).isEqualTo(guestResult.id());
            assertThat(persisted.matchId()).isEqualTo(matchId);
            assertThat(persisted.inviterPlayerId()).isEqualTo(inviterPlayerId);
            assertThat(persisted.name()).isEqualTo("Alex");
        }
    }

    @Test
    void shouldSerializeRemoveGuestAndCancelWithoutLeakingPersistenceExceptions() throws Exception {
        // Both operations lock the match row, so cancellation and guest removal serialize.
        // If removeGuest wins, the guest is deleted before cancellation; if cancel wins,
        // removeGuest rejects the cancelled match and the guest remains.
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var guest = attendanceService.addGuest(
                new AddGuestCommand(matchId, UUID.randomUUID(), "Alex"));
        var bothReady = new CountDownLatch(2);

        Throwable removeFailure = null;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var remove = executor.submit(() -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for removeGuest and cancel");
                }
                attendanceService.removeGuest(guest.id());
                return null;
            });
            var cancel = executor.submit(() -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for removeGuest and cancel");
                }
                matchService.cancel(matchId, "reason");
                return null;
            });

            try {
                remove.get(10, TimeUnit.SECONDS);
            } catch (ExecutionException exception) {
                removeFailure = exception.getCause();
            }
            assertThatCode(() -> cancel.get(10, TimeUnit.SECONDS))
                    .doesNotThrowAnyException();
        }

        var match = matchService.findById(matchId).orElseThrow();
        assertThat(match.status()).isEqualTo(MatchStatus.CANCELLED);
        var guests = attendanceService.findGuestsByMatchId(matchId);

        if (removeFailure != null) {
            assertThat(removeFailure)
                    .isInstanceOf(CannotRemoveGuestFromCancelledMatchException.class)
                    .hasMessage("Cannot remove guest from cancelled match: " + matchId)
                    .isNotInstanceOf(DataIntegrityViolationException.class)
                    .isNotInstanceOf(AttendancePersistenceException.class);
            assertThat(guests).hasSize(1);
            assertThat(guests.get(0).id()).isEqualTo(guest.id());
        } else {
            assertThat(guests).isEmpty();
        }
    }

    @Test
    void shouldAllowOnlyOneConcurrentDuplicateGuestInsertion() throws Exception {
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var inviterPlayerId = UUID.randomUUID();
        var command = new AddGuestCommand(matchId, inviterPlayerId, "Alex");
        var bothReady = new CountDownLatch(2);
        var successes = new ArrayList<Guest>();
        var failures = new ArrayList<Throwable>();

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Guest> addGuestTask = () -> {
                bothReady.countDown();
                if (!bothReady.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting for concurrent guest additions");
                }
                return attendanceService.addGuest(command);
            };
            var first = executor.submit(addGuestTask);
            var second = executor.submit(addGuestTask);

            for (var future : List.of(first, second)) {
                try {
                    successes.add(future.get(10, TimeUnit.SECONDS));
                } catch (ExecutionException exception) {
                    failures.add(exception.getCause());
                }
            }
        }

        assertThat(successes).hasSize(1);
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0))
                .isInstanceOf(DuplicateGuestException.class)
                .hasMessage("Guest 'Alex' already added by inviter %s for match %s"
                        .formatted(inviterPlayerId, matchId))
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(AttendancePersistenceException.class);

        var guests = attendanceService.findGuestsByMatchId(matchId);
        assertThat(guests).hasSize(1);
        var persisted = guests.get(0);
        assertThat(persisted.id()).isEqualTo(successes.get(0).id());
        assertThat(persisted.matchId()).isEqualTo(matchId);
        assertThat(persisted.inviterPlayerId()).isEqualTo(inviterPlayerId);
        assertThat(persisted.name()).isEqualTo("Alex");
    }

    @Test
    void shouldAllowOnlyOneConcurrentCaseInsensitiveDuplicateGuestInsertion() throws Exception {
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var inviterPlayerId = UUID.randomUUID();
        var firstCommand = new AddGuestCommand(matchId, inviterPlayerId, "Alex");
        var secondCommand = new AddGuestCommand(matchId, inviterPlayerId, "alex");
        var bothReady = new CountDownLatch(2);
        var successes = new ArrayList<Guest>();
        var failures = new ArrayList<Throwable>();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(addGuestTask(firstCommand, bothReady));
            var second = executor.submit(addGuestTask(secondCommand, bothReady));

            for (var future : List.of(first, second)) {
                try {
                    successes.add(future.get(10, TimeUnit.SECONDS));
                } catch (ExecutionException exception) {
                    failures.add(exception.getCause());
                }
            }
        }

        assertThat(successes).hasSize(1);
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0))
                .isInstanceOf(DuplicateGuestException.class)
                .hasMessageContaining("already added by inviter " + inviterPlayerId
                        + " for match " + matchId)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(AttendancePersistenceException.class);

        var guests = attendanceService.findGuestsByMatchId(matchId);
        assertThat(guests).hasSize(1);
        var persisted = guests.get(0);
        assertThat(persisted.id()).isEqualTo(successes.get(0).id());
        assertThat(persisted.matchId()).isEqualTo(matchId);
        assertThat(persisted.inviterPlayerId()).isEqualTo(inviterPlayerId);
        assertThat(persisted.name()).isEqualTo(successes.get(0).name());
        assertThat(persisted.name()).isIn("Alex", "alex");
    }

    private Callable<Guest> addGuestTask(AddGuestCommand command, CountDownLatch bothReady) {
        return () -> {
            bothReady.countDown();
            if (!bothReady.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent guest additions");
            }
            return attendanceService.addGuest(command);
        };
    }

    private Callable<Attendance> voteTask(
            UUID matchId,
            UUID playerId,
            AttendanceStatus status,
            CountDownLatch bothReady
    ) {
        return () -> {
            bothReady.countDown();
            if (!bothReady.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent attendance votes");
            }
            return attendanceService.vote(new VoteCommand(matchId, playerId, status));
        };
    }

    private List<AttendanceChangedEvent> awaitEvents(int expected) throws InterruptedException {
        var events = new ArrayList<AttendanceChangedEvent>();
        for (var i = 0; i < expected; i++) {
            var event = eventCollector.poll(5, TimeUnit.SECONDS);
            if (event == null) {
                throw new AssertionError(
                        "Timed out waiting for attendance event " + (i + 1) + " of " + expected);
            }
            events.add(event);
        }
        return events;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {

        @Bean
        AttendanceEventCollector attendanceEventCollector() {
            return new AttendanceEventCollector();
        }
    }

    public static class AttendanceEventCollector {

        private final BlockingQueue<AttendanceChangedEvent> events = new LinkedBlockingQueue<>();

        @ApplicationModuleListener
        public void onAttendanceChanged(AttendanceChangedEvent event) {
            events.offer(event);
        }

        public void clear() {
            events.clear();
        }

        public AttendanceChangedEvent poll(long timeout, TimeUnit unit) throws InterruptedException {
            return events.poll(timeout, unit);
        }
    }
}
