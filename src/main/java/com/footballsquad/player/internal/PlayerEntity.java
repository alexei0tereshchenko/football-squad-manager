package com.footballsquad.player.internal;

import com.footballsquad.player.Player;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "players")
public class PlayerEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    private String telegramUsername;

    protected PlayerEntity() {
    }

    private PlayerEntity(UUID id, String firstName, String lastName, String telegramUsername) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.telegramUsername = telegramUsername;
    }

    public static PlayerEntity from(Player player) {
        return new PlayerEntity(
                player.id(),
                player.firstName(),
                player.lastName(),
                player.telegramUsername()
        );
    }

    public Player toPlayer() {
        return new Player(id, firstName, lastName, telegramUsername);
    }

    public UUID getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getTelegramUsername() {
        return telegramUsername;
    }
}
