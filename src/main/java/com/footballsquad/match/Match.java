package com.footballsquad.match;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

public record Match(
        UUID id,
        LocalDateTime scheduledAt,
        String location,
        Integer maxPlayers,
        MatchStatus status,
        String cancellationReason
) {
    private static final int MAX_TEXT_LENGTH = 255;

    public Match {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(scheduledAt, "scheduledAt must not be null");
        Objects.requireNonNull(status, "status must not be null");

        location = normalizeText(location, "location");
        cancellationReason = normalizeCancellationReason(cancellationReason);

        if (maxPlayers != null && maxPlayers <= 0) {
            throw new IllegalArgumentException("maxPlayers must be greater than 0");
        }
        if (status == MatchStatus.SCHEDULED && cancellationReason != null) {
            throw new IllegalArgumentException("cancellationReason must be null for a scheduled match");
        }
        if (status == MatchStatus.CANCELLED && cancellationReason == null) {
            throw new IllegalArgumentException("cancellation reason must not be blank");
        }
    }

    public Match cancel(String reason) {
        if (status == MatchStatus.CANCELLED) {
            throw new IllegalStateException("Match is already cancelled");
        }
        if (reason == null || reason.trim().isBlank()) {
            throw new IllegalArgumentException("cancellation reason must not be blank");
        }
        return new Match(id, scheduledAt, location, maxPlayers, MatchStatus.CANCELLED, reason);
    }

    static String normalizeCancellationReason(String cancellationReason) {
        return normalizeText(cancellationReason, "cancellationReason");
    }

    private static String normalizeText(String value, String fieldName) {
        if (value == null) {
            return null;
        }
        var normalized = value.trim();
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(fieldName + " must not exceed " + MAX_TEXT_LENGTH + " characters");
        }
        return normalized;
    }
}
