package com.footballsquad.attendance.internal;

import com.footballsquad.attendance.Attendance;
import com.footballsquad.attendance.AttendanceStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.util.UUID;

class AttendanceUpsertRepositoryImpl implements AttendanceUpsertRepository {

    private static final String UPSERT_SQL = """
            INSERT INTO attendances (id, match_id, player_id, status)
            VALUES (:id, :matchId, :playerId, :status)
            ON CONFLICT (match_id, player_id) DO UPDATE SET
                status = EXCLUDED.status
            RETURNING id, match_id, player_id, status
            """;

    private final JdbcClient jdbcClient;

    AttendanceUpsertRepositoryImpl(DataSource dataSource) {
        this.jdbcClient = JdbcClient.create(dataSource);
    }

    @Override
    public Attendance upsert(UUID matchId, UUID playerId, AttendanceStatus status) {
        return jdbcClient.sql(UPSERT_SQL)
                .param("id", UUID.randomUUID())
                .param("matchId", matchId)
                .param("playerId", playerId)
                .param("status", status.name())
                .query((resultSet, rowNum) -> new Attendance(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("match_id", UUID.class),
                        resultSet.getObject("player_id", UUID.class),
                        AttendanceStatus.valueOf(resultSet.getString("status"))
                ))
                .single();
    }
}
