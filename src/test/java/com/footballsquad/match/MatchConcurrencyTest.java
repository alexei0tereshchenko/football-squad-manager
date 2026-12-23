package com.footballsquad.match;

import com.footballsquad.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.test.ApplicationModuleTest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@ApplicationModuleTest
@Import({TestcontainersConfiguration.class, MatchConcurrencyTest.EventCollectorConfiguration.class})
class MatchConcurrencyTest {

    @Autowired
    MatchService matchService;

    @Autowired
    MatchCancellationCollector eventCollector;

    @Test
    void shouldPublishSingleCancelledEventWhenCancelledConcurrently() throws Exception {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10));
        var matchId = created.id();
        var bothReady = new CountDownLatch(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(cancelTask(matchId, "reason-A", bothReady));
            var second = executor.submit(cancelTask(matchId, "reason-B", bothReady));

            assertThatCode(() -> {
                first.get(10, TimeUnit.SECONDS);
                second.get(10, TimeUnit.SECONDS);
            }).doesNotThrowAnyException();
        }

        var cancelledEvents = awaitCancelledEvents(matchId);
        assertThat(cancelledEvents).hasSize(1);

        var cancelled = matchService.findById(matchId).orElseThrow();
        assertThat(cancelled.status()).isEqualTo(MatchStatus.CANCELLED);
        assertThat(cancelled.cancellationReason()).isIn("reason-A", "reason-B");
        assertThat(cancelledEvents.get(0).reason()).isEqualTo(cancelled.cancellationReason());
    }

    private Callable<Void> cancelTask(UUID matchId, String reason, CountDownLatch bothReady) {
        return () -> {
            bothReady.countDown();
            if (!bothReady.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent cancel tasks");
            }
            matchService.cancel(matchId, reason);
            return null;
        };
    }

    private List<MatchCancelledEvent> awaitCancelledEvents(UUID matchId) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (eventCollector.cancelledEventsFor(matchId).isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        // Give any duplicate async listener invocations time to surface before asserting cardinality.
        Thread.sleep(100);
        return eventCollector.cancelledEventsFor(matchId);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {

        @Bean
        MatchCancellationCollector matchCancellationCollector() {
            return new MatchCancellationCollector();
        }
    }

    public static class MatchCancellationCollector {

        private final List<MatchCancelledEvent> cancelledEvents = new CopyOnWriteArrayList<>();

        @ApplicationModuleListener
        public void onMatchCancelled(MatchCancelledEvent event) {
            cancelledEvents.add(event);
        }

        List<MatchCancelledEvent> cancelledEventsFor(UUID matchId) {
            return cancelledEvents.stream()
                    .filter(event -> event.matchId().equals(matchId))
                    .toList();
        }
    }
}
