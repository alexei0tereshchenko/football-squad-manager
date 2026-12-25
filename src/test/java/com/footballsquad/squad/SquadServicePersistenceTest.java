package com.footballsquad.squad;

import com.footballsquad.match.Match;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import com.footballsquad.rating.RatingService;
import com.footballsquad.squad.internal.SquadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SquadServicePersistenceTest {

    private SquadRepository repository;
    private MatchService matchService;
    private RatingService ratingService;
    private ApplicationEventPublisher publisher;
    private SquadService squadService;

    @BeforeEach
    void setUp() {
        repository = mock(SquadRepository.class);
        matchService = mock(MatchService.class);
        ratingService = mock(RatingService.class);
        publisher = mock(ApplicationEventPublisher.class);
        squadService = new SquadService(repository, matchService, ratingService, publisher);
    }

    private UUID stubScheduledMatch() {
        var matchId = UUID.randomUUID();
        var match = new Match(
                matchId,
                LocalDateTime.now().plusDays(1),
                "Pitch 1",
                10,
                MatchStatus.SCHEDULED,
                null
        );
        when(matchService.findById(matchId)).thenReturn(Optional.of(match));
        when(repository.existsByMatchId(matchId)).thenReturn(false);
        when(ratingService.averageOutfieldByPlayers(any())).thenReturn(Map.of());
        when(ratingService.averageGoalkeepingByPlayers(any())).thenReturn(Map.of());
        return matchId;
    }

    @Test
    void shouldTranslateNonUniqueIntegrityViolationToSquadPersistenceException() {
        var matchId = stubScheduledMatch();
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: null value in column \"player_id\" violates not-null constraint")));

        var command = new CreateSquadCommand(matchId, List.of(UUID.randomUUID(), UUID.randomUUID()));

        assertThatThrownBy(() -> squadService.create(command))
                .isInstanceOf(SquadPersistenceException.class)
                .hasMessage("Failed to persist squad for match: " + matchId)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
        verifyNoInteractions(publisher);
    }

    @Test
    void shouldTranslateUniqueMatchIntegrityViolationToSquadAlreadyExistsException() {
        var matchId = stubScheduledMatch();
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: duplicate key value violates unique constraint \"uq_squads_match_id\"")));

        var command = new CreateSquadCommand(matchId, List.of(UUID.randomUUID(), UUID.randomUUID()));

        assertThatThrownBy(() -> squadService.create(command))
                .isInstanceOf(SquadAlreadyExistsException.class)
                .isNotInstanceOf(DataIntegrityViolationException.class)
                .hasMessage("Squad already exists for match: " + matchId)
                .hasNoCause();
        verifyNoInteractions(publisher);
    }
}
