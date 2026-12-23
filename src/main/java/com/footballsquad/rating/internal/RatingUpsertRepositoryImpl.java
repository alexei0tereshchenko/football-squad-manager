package com.footballsquad.rating.internal;

import com.footballsquad.rating.Rating;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.sql.Types;
import java.util.UUID;

class RatingUpsertRepositoryImpl implements RatingUpsertRepository {

    private static final String UPSERT_SQL = """
            INSERT INTO ratings (
                id,
                match_id,
                player_id,
                rater_id,
                finishing,
                attack_progression,
                defending,
                goalkeeping,
                comment
            )
            VALUES (
                :id,
                :matchId,
                :playerId,
                :raterId,
                :finishing,
                :attackProgression,
                :defending,
                :goalkeeping,
                :comment
            )
            ON CONFLICT (match_id, player_id, rater_id) DO UPDATE SET
                finishing = EXCLUDED.finishing,
                attack_progression = EXCLUDED.attack_progression,
                defending = EXCLUDED.defending,
                goalkeeping = EXCLUDED.goalkeeping,
                comment = EXCLUDED.comment
            RETURNING id, (xmax = 0) AS inserted
            """;

    private final JdbcClient jdbcClient;

    RatingUpsertRepositoryImpl(DataSource dataSource) {
        this.jdbcClient = JdbcClient.create(dataSource);
    }

    @Override
    public UpsertResult upsert(Rating rating) {
        return jdbcClient.sql(UPSERT_SQL)
                .param("id", rating.id())
                .param("matchId", rating.matchId())
                .param("playerId", rating.playerId())
                .param("raterId", rating.raterId())
                .param("finishing", rating.finishing(), Types.INTEGER)
                .param("attackProgression", rating.attackProgression(), Types.INTEGER)
                .param("defending", rating.defending(), Types.INTEGER)
                .param("goalkeeping", rating.goalkeeping(), Types.INTEGER)
                .param("comment", rating.comment(), Types.VARCHAR)
                .query((resultSet, rowNum) -> new UpsertResult(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getBoolean("inserted")
                ))
                .single();
    }
}
