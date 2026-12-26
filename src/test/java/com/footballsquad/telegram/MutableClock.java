package com.footballsquad.telegram;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;

final class MutableClock extends Clock {

    private Instant instant;
    private final ZoneId zone;

    MutableClock(Instant instant, ZoneId zone) {
        this.instant = Objects.requireNonNull(instant, "instant must not be null");
        this.zone = Objects.requireNonNull(zone, "zone must not be null");
    }

    synchronized void setInstant(Instant instant) {
        this.instant = Objects.requireNonNull(instant, "instant must not be null");
    }

    synchronized void advance(Duration duration) {
        this.instant = this.instant.plus(Objects.requireNonNull(duration, "duration must not be null"));
    }

    @Override
    public synchronized ZoneId getZone() {
        return zone;
    }

    @Override
    public synchronized Clock withZone(ZoneId zone) {
        return new MutableClock(instant, zone);
    }

    @Override
    public synchronized Instant instant() {
        return instant;
    }
}
