package com.footballsquad.player.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PlayerRepository extends JpaRepository<PlayerEntity, UUID> {

    boolean existsByTelegramUsername(String telegramUsername);

    @Query("""
            select p from PlayerEntity p
            where lower(trim(p.firstName)) = lower(:firstName)
              and lower(trim(p.lastName)) = lower(:lastName)
            """)
    List<PlayerEntity> findByFirstNameAndLastName(
            @Param("firstName") String firstName,
            @Param("lastName") String lastName);
}
