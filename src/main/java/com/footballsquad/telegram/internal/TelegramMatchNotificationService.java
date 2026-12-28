package com.footballsquad.telegram.internal;

import com.footballsquad.attendance.Attendance;
import com.footballsquad.attendance.AttendanceNotWritableException;
import com.footballsquad.attendance.AttendancePersistenceException;
import com.footballsquad.attendance.AttendanceService;
import com.footballsquad.attendance.AttendanceStatus;
import com.footballsquad.attendance.CannotVoteOnCancelledMatchException;
import com.footballsquad.attendance.VoteCommand;
import com.footballsquad.match.Match;
import com.footballsquad.match.MatchNotFoundException;
import com.footballsquad.match.MatchService;
import com.footballsquad.match.MatchStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class TelegramMatchNotificationService {

    private static final Logger log =
            LoggerFactory.getLogger(TelegramMatchNotificationService.class);
    private static final DateTimeFormatter MATCH_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd.MM HH:mm");

    private final MatchService matchService;
    private final TelegramMatchChatService chatService;
    private final AttendanceService attendanceService;
    private final TelegramPlayerBindingService bindingService;
    private final MessageSource messages;

    @Autowired
    private ObjectProvider<TelegramMessageSender> senderProvider;

    public TelegramMatchNotificationService(
            MatchService matchService,
            TelegramMatchChatService chatService,
            AttendanceService attendanceService,
            TelegramPlayerBindingService bindingService,
            @Qualifier("telegramMessageSource") MessageSource messages) {
        this.matchService = Objects.requireNonNull(matchService, "matchService must not be null");
        this.chatService = Objects.requireNonNull(chatService, "chatService must not be null");
        this.attendanceService = Objects.requireNonNull(
                attendanceService, "attendanceService must not be null");
        this.bindingService = Objects.requireNonNull(
                bindingService, "bindingService must not be null");
        this.messages = Objects.requireNonNull(messages, "messages must not be null");
    }

    public void sendPoll(UUID matchId, long chatId, TelegramMessageSender sender) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(sender, "sender must not be null");

        var match = matchService.findById(matchId).orElse(null);
        if (match == null) {
            log.warn("Cannot send attendance poll: match {} not found", matchId);
            return;
        }
        if (match.status() == MatchStatus.CANCELLED) {
            log.warn("Cannot send attendance poll: match {} is cancelled", matchId);
            return;
        }

        var text = msg(
                "poll.message",
                formatDate(match),
                locationText(match),
                maxPlayersText(match));
        var messageId = sender.sendMessage(chatId, text, pollKeyboard(matchId));
        try {
            chatService.upsertWithPollMessage(matchId, chatId, messageId);
        } catch (RuntimeException exception) {
            log.warn(
                    "Failed to persist Telegram poll message for match {} in chat {}",
                    matchId,
                    chatId,
                    exception);
        }
    }

    public String handleVoteCallback(
            long userId,
            long chatId,
            UUID matchId,
            String statusName) {
        Objects.requireNonNull(matchId, "matchId must not be null");

        var playerId = bindingService.findPlayerId(userId);
        if (playerId.isEmpty()) {
            return msg("poll.not_registered");
        }

        AttendanceStatus status;
        try {
            if (statusName == null) {
                throw new IllegalArgumentException("Attendance status must not be null");
            }
            status = AttendanceStatus.valueOf(statusName);
        } catch (IllegalArgumentException exception) {
            log.warn("Unsupported attendance status '{}' for match {}", statusName, matchId);
            return msg("poll.vote_failed");
        }

        try {
            attendanceService.vote(new VoteCommand(matchId, playerId.get(), status));
        } catch (CannotVoteOnCancelledMatchException | AttendanceNotWritableException exception) {
            log.warn("Cannot vote on unavailable match {}: {}", matchId, exception.getMessage());
            return msg("poll.match_cancelled");
        } catch (MatchNotFoundException exception) {
            log.warn("Cannot vote: match {} not found", matchId);
            return msg("poll.match_not_found");
        } catch (AttendancePersistenceException exception) {
            log.error("Failed to persist attendance vote for match {} and user {}",
                    matchId, userId, exception);
            return msg("poll.vote_failed");
        } catch (RuntimeException exception) {
            log.error("Unexpected failure while voting on match {} for user {}",
                    matchId, userId, exception);
            return msg("poll.vote_failed");
        }

        try {
            updatePollMessage(chatId, matchId);
        } catch (RuntimeException exception) {
            log.warn("Failed to update attendance poll message for match {}", matchId, exception);
        }
        return null;
    }

    private void updatePollMessage(long chatId, UUID matchId) {
        var mapping = chatService.findByMatchId(matchId).orElse(null);
        if (mapping == null) {
            log.warn("Cannot update attendance poll for match {}: chat mapping not found", matchId);
            return;
        }
        if (mapping.getPollMessageId() == null) {
            log.warn("Cannot update attendance poll for match {}: poll message is not recorded",
                    matchId);
            return;
        }
        var sender = senderProvider == null ? null : senderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("Cannot update attendance poll for match {}: Telegram sender unavailable",
                    matchId);
            return;
        }
        var match = matchService.findById(matchId).orElse(null);
        if (match == null) {
            log.warn("Cannot update attendance poll: match {} not found", matchId);
            return;
        }
        var counts = loadCounts(matchId);
        var text = msg(
                "poll.results",
                formatDate(match),
                locationText(match),
                maxPlayersText(match),
                String.valueOf(counts.going()),
                String.valueOf(counts.maybe()),
                String.valueOf(counts.notGoing()));
        sender.editMessageText(
                chatId,
                mapping.getPollMessageId(),
                text,
                pollKeyboard(matchId));
    }

    public void sendReminder(UUID matchId, long chatId, TelegramMessageSender sender) {
        Objects.requireNonNull(matchId, "matchId must not be null");
        Objects.requireNonNull(sender, "sender must not be null");

        var match = matchService.findById(matchId).orElse(null);
        if (match == null) {
            log.warn("Cannot send reminder: match {} not found", matchId);
            return;
        }
        if (match.status() == MatchStatus.CANCELLED) {
            log.warn("Cannot send reminder: match {} is cancelled", matchId);
            return;
        }

        var counts = loadCounts(matchId);
        var text = msg(
                "poll.reminder",
                formatDate(match),
                String.valueOf(counts.going()),
                String.valueOf(counts.maybe()),
                String.valueOf(counts.notGoing()));
        try {
            sender.sendMessage(chatId, text, null);
        } catch (RuntimeException exception) {
            log.warn("Failed to send reminder for match {} to chat {}", matchId, chatId, exception);
            throw exception;
        }
    }

    private VoteCounts loadCounts(UUID matchId) {
        int going = attendanceService.countAttendees(matchId);
        int maybe = 0;
        int notGoing = 0;
        for (Attendance attendance : attendanceService.findByMatchId(matchId)) {
            if (attendance.status() == AttendanceStatus.MAYBE) {
                maybe++;
            } else if (attendance.status() == AttendanceStatus.NOT_GOING) {
                notGoing++;
            }
        }
        return new VoteCounts(going, maybe, notGoing);
    }

    private InlineKeyboardMarkup pollKeyboard(UUID matchId) {
        var row = new InlineKeyboardRow();
        row.add(InlineKeyboardButton.builder()
                .text(msg("poll.button.going"))
                .callbackData(callbackData(matchId, AttendanceStatus.GOING))
                .build());
        row.add(InlineKeyboardButton.builder()
                .text(msg("poll.button.maybe"))
                .callbackData(callbackData(matchId, AttendanceStatus.MAYBE))
                .build());
        row.add(InlineKeyboardButton.builder()
                .text(msg("poll.button.not_going"))
                .callbackData(callbackData(matchId, AttendanceStatus.NOT_GOING))
                .build());
        return InlineKeyboardMarkup.builder().keyboard(List.of(row)).build();
    }

    private static String callbackData(UUID matchId, AttendanceStatus status) {
        return "attendance:vote:" + matchId + ":" + status.name();
    }

    private static String formatDate(Match match) {
        return match.scheduledAt().format(MATCH_DATE_FORMATTER);
    }

    private String locationText(Match match) {
        return match.location() == null ? msg("poll.no_location") : match.location();
    }

    private String maxPlayersText(Match match) {
        return match.maxPlayers() == null
                ? msg("poll.no_max_players")
                : String.valueOf(match.maxPlayers());
    }

    private String msg(String key, Object... args) {
        return messages.getMessage(key, args, TelegramLocale.TELEGRAM_LOCALE);
    }

    private record VoteCounts(int going, int maybe, int notGoing) {
    }
}
