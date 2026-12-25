package com.footballsquad.squad;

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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, SquadConcurrencyTest.EventCollectorConfiguration.class})
class SquadConcurrencyTest {

    @Autowired SquadService squadService;
    @Autowired MatchService matchService;
    @Autowired SquadEventCollector collector;

    @Test
    void shouldAllowOnlyOneSquadPerMatchUnderConcurrency() throws Exception {
        var matchId = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
        var players = List.of(UUID.randomUUID(), UUID.randomUUID());
        var command = new CreateSquadCommand(matchId, players);
        var ready = new CountDownLatch(2);

        int success = 0;
        int conflict = 0;

        try (var executor = Executors.newFixedThreadPool(2)) {
            var f1 = executor.submit(() -> {
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return squadService.create(command);
            });
            var f2 = executor.submit(() -> {
                ready.countDown();
                ready.await(5, TimeUnit.SECONDS);
                return squadService.create(command);
            });

            for (var future : List.of(f1, f2)) {
                try {
                    future.get(10, TimeUnit.SECONDS);
                    success++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(SquadAlreadyExistsException.class);
                    conflict++;
                }
            }
        }

        assertThat(success).isEqualTo(1);
        assertThat(conflict).isEqualTo(1);
        assertThat(squadService.findByMatchId(matchId)).isPresent();

        awaitEvent(matchId);
        assertThat(collector.eventsFor(matchId)).hasSize(1);
    }

    private void awaitEvent(UUID matchId) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (collector.eventsFor(matchId).isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        Thread.sleep(100);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {
        @Bean
        SquadEventCollector squadEventCollector() {
            return new SquadEventCollector();
        }
    }

    public static class SquadEventCollector {
        private final List<SquadCreatedEvent> events = new CopyOnWriteArrayList<>();

        @ApplicationModuleListener
        public void onSquadCreated(SquadCreatedEvent event) {
            events.add(event);
        }

        List<SquadCreatedEvent> eventsFor(UUID matchId) {
            return events.stream().filter(e -> e.matchId().equals(matchId)).toList();
        }
    }
}