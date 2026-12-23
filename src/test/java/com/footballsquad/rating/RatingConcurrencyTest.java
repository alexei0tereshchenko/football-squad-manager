package com.footballsquad.rating;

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
@Import({TestcontainersConfiguration.class, RatingConcurrencyTest.EventCollectorConfiguration.class})
class RatingConcurrencyTest {

    @Autowired
    RatingService ratingService;

    @Autowired
    MatchService matchService;

    @Autowired
    RatingEventCollector eventCollector;

    @Test
    void shouldHandleConcurrentFirstSubmissionsForSameKey() throws Exception {
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var playerId = UUID.randomUUID();
        var raterId = UUID.randomUUID();
        var bothReady = new CountDownLatch(2);
        var results = new ArrayList<Rating>();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(submitTask(matchId, playerId, raterId, 8, bothReady));
            var second = executor.submit(submitTask(matchId, playerId, raterId, 3, bothReady));

            assertThatCode(() -> {
                results.add(first.get(10, TimeUnit.SECONDS));
                results.add(second.get(10, TimeUnit.SECONDS));
            }).doesNotThrowAnyException();
        }

        var ratings = ratingService.findByMatchId(matchId);
        assertThat(ratings).hasSize(1);
        var persisted = ratings.get(0);
        assertThat(results).allSatisfy(rating -> {
            assertThat(rating.id()).isEqualTo(persisted.id());
            assertThat(rating.matchId()).isEqualTo(matchId);
            assertThat(rating.playerId()).isEqualTo(playerId);
            assertThat(rating.raterId()).isEqualTo(raterId);
        });

        var events = awaitEvents(matchId, playerId, raterId);
        assertThat(events).hasSize(2);
        assertThat(events).filteredOn(RatingSubmittedEvent.class::isInstance).hasSize(1);
        assertThat(events).filteredOn(RatingUpdatedEvent.class::isInstance).hasSize(1);
    }

    private Callable<Rating> submitTask(
            UUID matchId,
            UUID playerId,
            UUID raterId,
            int score,
            CountDownLatch bothReady
    ) {
        return () -> {
            bothReady.countDown();
            if (!bothReady.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent rating submissions");
            }
            return ratingService.submit(new CreateRatingCommand(
                    matchId,
                    playerId,
                    raterId,
                    score,
                    score,
                    score,
                    null,
                    "score-" + score
            ));
        };
    }

    private List<Object> awaitEvents(UUID matchId, UUID playerId, UUID raterId) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (eventCollector.eventsFor(matchId, playerId, raterId).size() < 2
                && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        // Give any duplicate async listener invocations time to surface before asserting cardinality.
        Thread.sleep(100);
        return eventCollector.eventsFor(matchId, playerId, raterId);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {

        @Bean
        RatingEventCollector ratingEventCollector() {
            return new RatingEventCollector();
        }
    }

    public static class RatingEventCollector {

        private final List<Object> events = new CopyOnWriteArrayList<>();

        @ApplicationModuleListener
        public void onRatingSubmitted(RatingSubmittedEvent event) {
            events.add(event);
        }

        @ApplicationModuleListener
        public void onRatingUpdated(RatingUpdatedEvent event) {
            events.add(event);
        }

        List<Object> eventsFor(UUID matchId, UUID playerId, UUID raterId) {
            return events.stream()
                    .filter(event -> switch (event) {
                        case RatingSubmittedEvent submitted -> submitted.matchId().equals(matchId)
                                && submitted.playerId().equals(playerId)
                                && submitted.raterId().equals(raterId);
                        case RatingUpdatedEvent updated -> updated.matchId().equals(matchId)
                                && updated.playerId().equals(playerId)
                                && updated.raterId().equals(raterId);
                        default -> false;
                    })
                    .toList();
        }
    }
}
