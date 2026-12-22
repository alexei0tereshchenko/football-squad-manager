package com.footballsquad.player;

import com.footballsquad.player.internal.PlayerEntity;
import com.footballsquad.player.internal.PlayerRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class PlayerService {

    private final PlayerRepository playerRepository;
    private final ApplicationEventPublisher eventPublisher;

    public PlayerService(PlayerRepository playerRepository, ApplicationEventPublisher eventPublisher) {
        this.playerRepository = playerRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public Player create(CreatePlayerCommand command) {
        var player = new Player(
                UUID.randomUUID(),
                command.firstName(),
                command.lastName(),
                command.telegramUsername()
        );
        playerRepository.save(PlayerEntity.from(player));
        eventPublisher.publishEvent(new PlayerCreatedEvent(
                player.id(),
                player.firstName(),
                player.lastName(),
                player.telegramUsername()
        ));
        return player;
    }
}
