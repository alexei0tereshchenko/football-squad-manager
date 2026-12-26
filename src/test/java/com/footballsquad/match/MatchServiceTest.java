package com.footballsquad.match;

import com.footballsquad.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

@ApplicationModuleTest
@Import({TestcontainersConfiguration.class, MatchServiceTest.EventCollectorConfiguration.class})
@RecordApplicationEvents
class MatchServiceTest {

    @Autowired
    MatchService matchService;

    @Autowired
    ApplicationEvents events;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    MatchEventCollector eventCollector;

    @Test
    void shouldCreateMatchAndPublishEvent(Scenario scenario) {
        var command = new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10);

        scenario.stimulate(() -> matchService.create(command))
                .andWaitForEventOfType(MatchCreatedEvent.class)
                .matching(e -> "Pitch 1".equals(e.location()))
                .toArrive();
    }

    @Test
    void shouldPersistCreatedMatch() {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10));

        var found = matchService.findById(created.id());

        assertThat(found).isPresent();
        assertThat(found.get().location()).isEqualTo("Pitch 1");
        assertThat(found.get().status()).isEqualTo(MatchStatus.SCHEDULED);
    }

    @Test
    void shouldLockExistingMatchAndReturnEmptyForUnknownMatch() {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10));

        var locked = matchService.lockById(created.id());
        assertThat(locked).isPresent();
        assertThat(locked.get().id()).isEqualTo(created.id());
        assertThat(locked.get().status()).isEqualTo(MatchStatus.SCHEDULED);
        assertThat(matchService.lockById(UUID.randomUUID())).isEmpty();
        assertThatThrownBy(() -> matchService.lockById(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("matchId");
    }

    @Test
    void shouldCancelMatchAndPublishEvent(Scenario scenario) {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), null, null));

        scenario.stimulate(() -> matchService.cancel(created.id(), "not enough players"))
                .andWaitForEventOfType(MatchCancelledEvent.class)
                .matching(e -> e.matchId().equals(created.id()) && "not enough players".equals(e.reason()))
                .toArrive();

        var cancelled = matchService.findById(created.id()).orElseThrow();
        assertThat(cancelled.status()).isEqualTo(MatchStatus.CANCELLED);
        assertThat(cancelled.cancellationReason()).isEqualTo("not enough players");
    }

    @Test
    void shouldBeIdempotentOnRepeatedCancel() {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), null, null));

        matchService.cancel(created.id(), "first");
        matchService.cancel(created.id(), "second");

        var cancelled = matchService.findById(created.id()).orElseThrow();
        assertThat(cancelled.status()).isEqualTo(MatchStatus.CANCELLED);
        assertThat(cancelled.cancellationReason()).isEqualTo("first");
    }

    @Test
    void shouldThrowWhenCreateCommandIsNull() {
        assertThatThrownBy(() -> matchService.create(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("command");
    }

    @Test
    void shouldThrowWhenCancellingWithBlankReason() {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), null, null));

        assertThatThrownBy(() -> matchService.cancel(created.id(), " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");

        var match = matchService.findById(created.id()).orElseThrow();
        assertThat(match.status()).isEqualTo(MatchStatus.SCHEDULED);
        assertThat(match.cancellationReason()).isNull();
    }

    @Test
    void shouldThrowWhenCancellingUnknownMatch() {
        assertThatThrownBy(() -> matchService.cancel(UUID.randomUUID(), "reason"))
                .isInstanceOf(MatchNotFoundException.class);
    }

    @Test
    void shouldNotPersistOrPublishCreatedEventWhenTransactionRollsBack() {
        var createdId = new AtomicReference<UUID>();
        var command = new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10);

        transactionTemplate.executeWithoutResult(status -> {
            var created = matchService.create(command);
            createdId.set(created.id());
            status.setRollbackOnly();
        });

        assertThat(matchService.findById(createdId.get())).isEmpty();
        assertThat(events.stream(MatchCreatedEvent.class)
                .filter(event -> event.matchId().equals(createdId.get()))).isEmpty();
        assertThat(eventCollector.createdEventsFor(createdId.get())).isEmpty();
    }

    @Test
    void shouldNotPersistOrPublishCancelledEventWhenTransactionRollsBack() {
        var created = matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10));

        transactionTemplate.executeWithoutResult(status -> {
            matchService.cancel(created.id(), "not enough players");
            status.setRollbackOnly();
        });

        var match = matchService.findById(created.id()).orElseThrow();
        assertThat(match.status()).isEqualTo(MatchStatus.SCHEDULED);
        assertThat(match.cancellationReason()).isNull();
        assertThat(events.stream(MatchCancelledEvent.class)
                .filter(event -> event.matchId().equals(created.id()))).isEmpty();
        assertThat(eventCollector.cancelledEventsFor(created.id())).isEmpty();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventCollectorConfiguration {

        @Bean
        MatchEventCollector matchEventCollector() {
            return new MatchEventCollector();
        }
    }

    public static class MatchEventCollector {

        private final List<MatchCreatedEvent> createdEvents = new CopyOnWriteArrayList<>();
        private final List<MatchCancelledEvent> cancelledEvents = new CopyOnWriteArrayList<>();

        @ApplicationModuleListener
        public void onMatchCreated(MatchCreatedEvent event) {
            createdEvents.add(event);
        }

        @ApplicationModuleListener
        public void onMatchCancelled(MatchCancelledEvent event) {
            cancelledEvents.add(event);
        }

        List<MatchCreatedEvent> createdEventsFor(UUID matchId) {
            return createdEvents.stream()
                    .filter(event -> event.matchId().equals(matchId))
                    .toList();
        }

        List<MatchCancelledEvent> cancelledEventsFor(UUID matchId) {
            return cancelledEvents.stream()
                    .filter(event -> event.matchId().equals(matchId))
                    .toList();
        }
    }
}