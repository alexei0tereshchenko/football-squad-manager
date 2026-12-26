# Football Squad Manager

Platform for amateur 5-a-side football teams: Telegram polls for match booking, balanced squad
assignment, and player ratings — manual today, AI/video-assisted tomorrow.

Built as a **modular monolith** with a documented path to horizontal scaling: virtual sharding,
idempotent vote handling, S3-compatible video storage, and k3d-based local deployment.

---

## Why this project?

Amateur football runs on chats and spreadsheets. A group of 20 friends plays twice a week — booking
a pitch, splitting into balanced teams, and collecting feedback after the game is still manual. This
project turns that routine into a small, reliable system.

It is also an engineering playground for patterns that matter at scale: **idempotency**, **sharding**,
**event-driven module boundaries**, and **pluggable rating engines**.

---

## Current status

- `player` module is implemented: player profiles, unique optional Telegram username, `PlayerService`,
  `PlayerCreatedEvent` (published after transaction commit), Flyway-managed schema.
- `match` module is implemented: match lifecycle (create, cancel) with `MatchCreatedEvent` and
  `MatchCancelledEvent`, Flyway-managed schema.
- `rating` module is implemented: manual post-match ratings with either three outfield parameters or
  a single goalkeeping parameter, `RatingSubmittedEvent` and `RatingUpdatedEvent`, Flyway-managed
  schema.
- `squad` module is implemented: one squad per match with balanced team assignment based on ratings
  (outfield average, else goalkeeping average, else default 5.0), `SquadCreatedEvent`, Flyway-managed
  schema.
- `attendance` module is implemented (domain service; bot integration pending): per-match attendance
  votes (`GOING` / `NOT_GOING`) and guests with tracked inviter, `AttendanceChangedEvent`,
  `GuestAddedEvent`, `GuestRemovedEvent`, Flyway-managed schema.
- `telegram` module is partially implemented: long polling bot with `/start` and `/create_match`
  commands.
- CI builds and tests the project and publishes a Docker image to GHCR.
- CD deploys the image to a local Windows machine through a self-hosted GitHub Actions runner using
  Docker Compose.
- The local deployment is exposed to the internet through Tailscale Funnel.
- Other modules (`storage`, `sharding`, `shared`) are planned and not yet implemented.
- Sharding, automated backups, S3 storage, and k3d are intentionally deferred.

---

## Features

### Implemented

- **Player profiles** — first name, last name, optional Telegram username.
- **Player domain events** — `PlayerCreatedEvent` for module-to-module integration.
- **Match lifecycle** — create/schedule and cancel matches (manual or via external trigger).
- **Manual post-match ratings** — other players rate a player using either three outfield
  parameters (finishing, attack progression, defending) or a single goalkeeping parameter, with
  an optional comment.
- **Balanced squad assignment** — one squad per match, splitting players into teams whose sizes
  differ by at most one, based on outfield average ratings, else goalkeeping average ratings, else
  a default rating of 5.0.
- **Attendance votes and guests** — players vote `GOING` or `NOT_GOING` per match; guests can be
  added to a match with the inviter tracked. Guests are not rated and do not vote.
- **Telegram bot commands (partial)** - long polling bot with `/start` and `/create_match`. Running
  `/create_match` without arguments starts an interactive wizard with inline date/time buttons and text
  prompts for location and max players; `/create_match` with arguments uses the one-shot command parser.

### Planned

- **Telegram booking polls** — publish a poll and collect votes on top of the initial bot commands.
- **AI/video-assisted rating** — pluggable rating engines on top of manual ratings later.
- **Data portability** — database dumps and S3-compatible video storage are first-class concerns, so
  the app can move between machines without data loss.
- **Scale-ready design** — virtual sharding by team, idempotent writes, and a modular monolith that
  can be decomposed later.

---

## Tech stack

| Layer                  | Choice                                                                     |
|------------------------|----------------------------------------------------------------------------|
| Language / Runtime     | Java 21 (LTS)                                                              |
| Framework              | Spring Boot 4.2.x                                                          |
| Modularity             | Spring Modulith (package-by-module, architecture tests)                    |
| Database               | PostgreSQL 16 (single instance for now; Flyway migrations)                 |
| Messaging (in-process) | Spring `ApplicationEventPublisher` → later RabbitMQ/Kafka                  |
| Object storage         | S3-compatible API — planned (RustFS locally, any S3 provider later)        |
| Testing                | JUnit 5, Testcontainers (`@ServiceConnection`), Spring Modulith `Scenario` |
| CI/CD                  | GitHub Actions → GHCR → self-hosted Windows runner → Docker Compose        |
| External access        | Tailscale Funnel (HTTPS)                                                   |
| Local Kubernetes       | k3d — planned                                                              |

---

## Architecture at a glance

```mermaid
flowchart LR
    TG([Telegram Platform])

    subgraph App [football-squad-manager - Spring Boot]
        direction TB
        T[telegram] --> M[match]
        M --> S[squad]
        S --> R[rating]
        P[player] --> R
    end

    DB[(PostgreSQL\nsingle instance now)]
    S3[(RustFS / S3\nvideo storage - planned)]

    TG -- "Webhook / Long Polling" --> App
    App -- "State" --> DB
    App -- "Video" --> S3
```

## Module status

```text
com.footballsquad
├── player/     # Implemented
├── rating/     # Implemented
├── match/      # Implemented
├── squad/      # Implemented
├── attendance/ # Implemented (bot integration pending)
├── telegram/   # Partially implemented
├── storage/    # Planned
├── sharding/   # Planned / deferred
└── shared/     # Planned
```

## Local development

Prerequisites: Java 21, Docker, and a .env file with:

```env
POSTGRES_DB=mydatabase
POSTGRES_USER=myuser
POSTGRES_PASSWORD=your-password
```

The Telegram bot is opt-in. To enable it locally, add to `.env`:

```env
TELEGRAM_BOT_ENABLED=true
TELEGRAM_BOT_KEY=<token from BotFather>
TELEGRAM_BOT_USERNAME=<bot username without @>
```

Without `TELEGRAM_BOT_ENABLED=true`, the app runs without the bot.

The Telegram bot is fail-closed: when enabled it refuses to start unless `TELEGRAM_BOT_ALLOWED_CHAT_IDS` or `TELEGRAM_BOT_ALLOWED_USER_IDS` is set, or `TELEGRAM_BOT_ALLOW_ALL=true` is explicitly configured. Telegram access is fail-closed: when the bot is enabled, configure at least one whitelist via `TELEGRAM_BOT_ALLOWED_CHAT_IDS` and/or `TELEGRAM_BOT_ALLOWED_USER_IDS` (comma-separated numeric IDs). When both whitelists are set, matching either the chat or the user is sufficient. For open mode (not recommended for group chats), set `TELEGRAM_BOT_ALLOW_ALL=true`; this fallback applies only when both whitelists are empty.

Common commands:

```powershell
# Full verification (requires Docker for Testcontainers)
.\mvnw.cmd -B verify

# Run a single test
.\mvnw.cmd test -Dtest=PlayerTest
```

Local PostgreSQL is started through compose.yaml on fixed loopback host port 127.0.0.1:5432.
There are no datasource defaults in `application.properties`: local runs use Spring Boot Docker
Compose with `.env`, deployment supplies `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD`, and tests use Testcontainers
`@ServiceConnection` via the shared `TestcontainersConfiguration`. Integration tests require Docker.

## Deployment

CI publishes ghcr.io/alexei0tereshchenko/football-squad-manager:latest on pushes to main.

CD runs on a self-hosted Windows runner after a successful CI run and deploys with
docker-compose.deploy.yml.

The application listens on port 8080; PostgreSQL is not published to the host in the deployment
compose file.

External access is provided by Tailscale Funnel over HTTPS.
