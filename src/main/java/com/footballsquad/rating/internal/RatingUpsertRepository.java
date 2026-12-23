package com.footballsquad.rating.internal;

import com.footballsquad.rating.Rating;

import java.util.UUID;

public interface RatingUpsertRepository {

    UpsertResult upsert(Rating rating);

    record UpsertResult(UUID id, boolean inserted) {
    }
}
