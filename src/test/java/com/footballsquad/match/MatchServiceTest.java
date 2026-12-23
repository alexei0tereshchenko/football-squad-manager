package com.footballsquad.match;

import com.footballsquad.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
class MatchServiceTest {

    @Autowired
    MatchService matchService;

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
    void shouldThrowWhenCancellingUnknownMatch() {
        assertThatThrownBy(() -> matchService.cancel(UUID.randomUUID(), "reason"))
                .isInstanceOf(MatchNotFoundException.class);
    }
}