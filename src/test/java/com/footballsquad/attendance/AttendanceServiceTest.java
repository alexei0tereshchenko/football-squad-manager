package com.footballsquad.attendance;

import com.footballsquad.TestcontainersConfiguration;
import com.footballsquad.match.CreateMatchCommand;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
class AttendanceServiceTest {

    @Autowired
    AttendanceService attendanceService;

    @Autowired
    MatchService matchService;

    private UUID createMatch() {
        return matchService.create(
                new CreateMatchCommand(LocalDateTime.now().plusDays(1), "Pitch 1", 10)).id();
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
        matchService.cancel(matchId, "not enough players");

        assertThat(attendanceService.findByMatchId(matchId)).hasSize(1);
        assertThat(attendanceService.countAttendees(matchId)).isEqualTo(1);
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
}
