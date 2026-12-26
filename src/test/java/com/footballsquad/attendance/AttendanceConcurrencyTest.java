package com.footballsquad.attendance;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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

        var events = awaitEvents(matchId, playerId);
        assertThat(events).hasSize(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.matchId()).isEqualTo(matchId);
            assertThat(event.playerId()).isEqualTo(playerId);
        });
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

    private List<AttendanceChangedEvent> awaitEvents(UUID matchId, UUID playerId)
            throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (eventCollector.eventsFor(matchId, playerId).size() < 2
                && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        Thread.sleep(100);
        return eventCollector.eventsFor(matchId, playerId);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {

        @Bean
        AttendanceEventCollector attendanceEventCollector() {
            return new AttendanceEventCollector();
        }
    }

    public static class AttendanceEventCollector {

        private final List<AttendanceChangedEvent> events = new CopyOnWriteArrayList<>();

        @ApplicationModuleListener
        public void onAttendanceChanged(AttendanceChangedEvent event) {
            events.add(event);
        }

        List<AttendanceChangedEvent> eventsFor(UUID matchId, UUID playerId) {
            return events.stream()
                    .filter(event -> event.matchId().equals(matchId)
                            && event.playerId().equals(playerId))
                    .toList();
        }
    }
}
