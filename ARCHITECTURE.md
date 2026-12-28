# Architecture

## Overview

`football-squad-manager` is a modular monolith built with Spring Boot and Spring Modulith.
Base package: `com.footballsquad`. Modules are package-by-module; Spring Modulith enforces
module boundaries and `ModularityTests` verifies them on every build.

Each module exposes a public API in its root package and keeps implementation details in
`<module>.internal`. Other modules may depend only on public types or domain events; they must
never reference `<module>.internal` directly.

## Modules

| Module       | Status                                | Responsibility                                                                                                                                                                    |
|--------------|---------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `player`     | Implemented                           | Player profiles: identity, names, optional Telegram username. Publishes `PlayerCreatedEvent`.                                                                                     |
| `rating`     | Implemented                           | Post-match player ratings: manual outfield or goalkeeping scores. Publishes `RatingSubmittedEvent` and `RatingUpdatedEvent`. `RatingEngine` SPI deferred.                         |
| `match`      | Implemented                           | Match lifecycle: creation and cancellation. Publishes `MatchCreatedEvent` and `MatchCancelledEvent`. Scheduling and booking polls are external triggers, not part of this module. |
| `squad`      | Implemented                           | Team balancing and squad persistence: one squad per match, balanced by ratings. Publishes `SquadCreatedEvent`.                                                                    |
| `attendance` | Implemented (bot integration pending) | Per-match attendance votes (`GOING` / `NOT_GOING`) and guests with tracked inviter. Publishes `AttendanceChangedEvent`, `GuestAddedEvent`, `GuestRemovedEvent`.                   |
| `telegram`   | Partially implemented                 | Inbound long polling adapter: `/start` and `/create_match`. Depends on the public `match` API and later other domain modules.                                                     |
| `storage`    | Planned                               | `VideoStorage` abstraction (S3-compatible or local).                                                                                                                              |
| `sharding`   | Planned / deferred                    | `ShardRouter` and virtual shard mapping. Not needed for the current single-node setup.                                                                                            |
| `shared`     | Planned                               | Cross-cutting concerns: events, idempotency, configuration.                                                                                                                       |

Current package layout:

```text
com.footballsquad
├── player/                  # Implemented
│   ├── Player.java          # Public domain model (record)
│   ├── CreatePlayerCommand.java
│   ├── PlayerService.java
│   ├── PlayerCreatedEvent.java
│   └── internal/
│       ├── PlayerEntity.java
│       └── PlayerRepository.java
├── match/                   # Implemented
│   ├── Match.java           # Public domain model (record)
│   ├── MatchStatus.java
│   ├── CreateMatchCommand.java
│   ├── MatchService.java
│   ├── MatchCreatedEvent.java
│   ├── MatchCancelledEvent.java
│   ├── MatchNotFoundException.java
│   └── internal/
│       ├── MatchEntity.java
│       └── MatchRepository.java
├── rating/                  # Implemented
│   ├── Rating.java          # Public domain model (record)
│   ├── CreateRatingCommand.java
│   ├── RatingService.java
│   ├── RatingSubmittedEvent.java
│   ├── RatingUpdatedEvent.java
│   ├── CannotRateCancelledMatchException.java
│   └── internal/
│       ├── RatingEntity.java
│       └── RatingRepository.java
├── squad/                   # Implemented
│   ├── Squad.java           # Public domain model (record)
│   ├── CreateSquadCommand.java
│   ├── TeamBalancer.java
│   ├── SquadService.java
│   ├── SquadCreatedEvent.java
│   ├── SquadAlreadyExistsException.java
│   ├── CannotCreateSquadForCancelledMatchException.java
│   ├── SquadExceedsMatchCapacityException.java
│   ├── SquadPersistenceException.java
│   └── internal/
│       ├── SquadEntity.java
│       └── SquadRepository.java
├── attendance/              # Implemented (bot integration pending)
│   ├── Attendance.java      # Public domain model (record)
│   ├── AttendanceStatus.java
│   ├── Guest.java           # Public domain model (record)
│   ├── VoteCommand.java
│   ├── AddGuestCommand.java
│   ├── AttendanceService.java
│   ├── AttendanceChangedEvent.java
│   ├── GuestAddedEvent.java
│   ├── GuestRemovedEvent.java
│   ├── CannotVoteOnCancelledMatchException.java
│   ├── CannotAddGuestToCancelledMatchException.java
│   ├── CannotRemoveGuestFromCancelledMatchException.java
│   ├── DuplicateGuestException.java
│   ├── AttendancePersistenceException.java
│   ├── GuestNotFoundException.java
│   └── internal/
│       ├── AttendanceEntity.java
│       ├── AttendanceRepository.java
│       ├── AttendanceUpsertRepository.java
│       ├── AttendanceUpsertRepositoryImpl.java
│       ├── GuestEntity.java
│       └── GuestRepository.java
├── telegram/                # Partially implemented (inbound adapter; no public API)
│   └── internal/
│       ├── TelegramBot.java
│       ├── TelegramCommandHandler.java
│       ├── TelegramWizard.java
│       ├── TelegramMessageSender.java
│       ├── TelegramCommandParser.java
│       ├── TelegramDraftCleanupScheduler.java
│       ├── TelegramLocale.java
│       ├── TelegramMessagesConfiguration.java
│       └── TelegramAuthorization.java
├── storage/                 # Planned
├── sharding/                # Planned / deferred
└── shared/                  # Planned
```

## Domain decisions

No fixed player position. The game is 5-a-side mini-football with rotating goalkeepers, so a
permanent Position field would be misleading. Player roles are situational.

Ratings are not stored on Player. currentRating is a derived value owned by the rating
module, not a source-of-truth field in player. This avoids two sources of truth and keeps rating
history possible.

Manual rating parameters: `finishing`, `attackProgression`, `defending`, and `goalkeeping`.
Outfield ratings provide all three outfield parameters and no `goalkeeping`; goalkeeping ratings
provide only `goalkeeping`. Outfield and goalkeeping parameters are mutually exclusive. Score values
are integers in the range 1–10, and `comment` is optional, trimmed, and limited to 500 characters.

Rating rules:

- The rater is another player (or a future AI engine).
- Ratings are unique by `(matchId, playerId, raterId)`; submitting again updates the existing rating.
- The match must exist and must not be cancelled. Player and rater existence is not validated yet
  (no cross-module FK checks).
- Averages are computed separately for outfield parameters and goalkeeping.
- The `RatingEngine` SPI is deferred.
- Additional parameters should be added only if UX stays manageable (10–12 players rated after each
  match).

Bot authorization is fail-closed. Empty whitelists with allow-all=false block startup. Matching is logical OR across chat and user whitelists. Unauthorized commands are ignored silently (no reply) to avoid leaking the bot's existence.

Telegram username is optional. Normalization and validation rules live in Player.

Player is a public record; persistence details stay in player.internal. This keeps JPA
details out of the public module API.

- Match owns only lifecycle (create, cancel). Player participation, squads, votes and ratings belong
  to other modules.
- Scheduling and "not enough players" are external triggers; `match` does not count players or run a
  scheduler.
- `MatchStatus` currently has `SCHEDULED` and `CANCELLED`; `FINISHED` will be added when rating exists.
- Cancel is idempotent at the service level; domain `cancel` on an already cancelled match throws
  `IllegalStateException`.
- `MatchService.lockById` acquires a pessimistic write lock on the match row; `cancel` also locks the
  row before transitioning. Attendance write paths use `lockById` so concurrent cancellations and
  attendance writes serialize on the match row until commit. `findById` remains unlocked/read-only.

Attendance rules:

- Attendance is separate from the match lifecycle; match owns creation and cancellation only.
- One attendance row per `(matchId, playerId)`; voting again updates the existing status.
- `vote` is a single DB upsert (`INSERT ... ON CONFLICT (match_id, player_id) DO UPDATE`) — no
  read-then-write; events are published after commit.
- Guests belong to a match, have an `inviterPlayerId` and a name, are not rated and do not vote.
- Write methods of `attendance` (`vote`, `addGuest`, `removeGuest`) acquire a pessimistic write lock
  on the match row via `MatchService.lockById(...)`. `MatchService.cancel` acquires the same lock, so
  cancellation and attendance mutations serialize per match. Reads do not lock.
- Guest name uniqueness is case-insensitive via the `lower(name)` unique index
  `uq_guests_match_inviter_name_lower` added in `V8__guests_case_insensitive_unique.sql`:
  duplicate submissions by the same inviter return `DuplicateGuestException`; the stored display
  name keeps the trimmed original case. `attendances.match_id` and `guests.match_id` have FK
  constraints to `matches(id)` ON DELETE CASCADE. Player references (`player_id`,
  `inviter_player_id`) have no FK constraints and are not validated by `attendance` by design.
- Read methods of attendance (`findByMatchId`, `findGuestsByMatchId`, `countAttendees`) throw
  `MatchNotFoundException` for unknown `matchId`, consistent with write methods. Reads are allowed on
  cancelled matches.
- Attendance writes are only allowed for `SCHEDULED` matches. `CANCELLED` and any future
  non-`SCHEDULED` statuses are rejected: cancelled matches use `CannotVoteOnCancelledMatchException`,
  `CannotAddGuestToCancelledMatchException`, and `CannotRemoveGuestFromCancelledMatchException`;
  future non-`SCHEDULED` statuses use `AttendanceNotWritableException`.
- `removeGuest` uses count-based delete; concurrent removal produces one success and one
  `GuestNotFoundException`; only the successful removal publishes `GuestRemovedEvent`.
- `countAttendees` counts `GOING` attendance rows plus guests for the match via repository count
  queries.
- Unexpected persistence integrity violations in `attendance` are translated to
  `AttendancePersistenceException`, never leaked as raw `DataIntegrityViolationException`.
- `attendance` depends only on the public `match` API (`MatchService`, `MatchStatus`,
  `MatchNotFoundException`), never on `player` or `telegram`, and never references `match.internal`.

Squad rules:

- One squad per match (`match_id` is unique); creating a squad for a match that already has one
  fails with `SquadAlreadyExistsException`.
- Squad creation checks match status but does not lock the match row. A concurrent cancellation can race with squad creation (low-risk TOCTOU accepted at current scale).
- When the match defines `maxPlayers`, squad size may not exceed it; `null` means no capacity limit.
- Team sizes differ by at most one, and every squad team is non-empty with unique player ids.
- Balancing heuristic: sort players by rating descending, tie-break by UUID string ascending, then
  assign each player to the team with the smaller rating sum (subject to the maximum team size).
  When sums tie, prefer the team with fewer players, then team A.
- Player ratings come from outfield averages, else goalkeeping averages, else a default of 5.0.
- The database enforces unique (squad_id, position) per team table. Cross-team duplicate players are validated in the domain (Squad compact constructor) only; there is no DB-level cross-table exclusion. At this scale the domain check is sufficient.
- `squad` depends on the public `match` and `rating` APIs; it does not reference their `internal`
  packages.
- squad does not validate that each playerId exists in the player module; guests without a profile are allowed by design.
- unexpected persistence integrity failures are translated to `SquadPersistenceException`, never leaked as raw `DataIntegrityViolationException`.
- Rebalancing a persisted squad is deferred.

Telegram adapter:

- `telegram` is an inbound adapter. It depends on the public `match` API (`MatchService`,
  `CreateMatchCommand`, `Match`, `MatchStatus`) and later on other public domain module APIs; it
  must never reference any module's `internal` package.
- Long polling and the `/start` and `/create_match` commands are implemented. Bot startup is
  controlled by `telegram.bot.enabled` (default false; opt-in). The wizard bean is opt-in with the
  same property. Telegram scheduling is gated by bot enabled: all schedulers and the
  `@EnableScheduling` configuration require both `telegram.bot.enabled=true` and
  `telegram.scheduling.enabled=true` (default true), so bot-disabled contexts create no scheduler
  threads. The cleanup scheduler uses a dedicated daemon executor rather than global
  `@EnableScheduling`.
- Reminder delivery uses a DB claim (`UPDATE ... WHERE reminder_sent_at IS NULL`) to prevent
  duplicates under overlap/crash. Trade-off: a crash between claim and send may drop the reminder
  instead of resending.
- `/create_match` without arguments starts an interactive wizard: inline date/time buttons, then text
  prompts for location and max players, followed by a confirmation/cancel keyboard before creating the
  match. Wizard state is in-memory, keyed by `(chatId, userId)`, with a 30-minute TTL. Concurrent updates
  to a single draft are synchronized; confirm is atomic to prevent duplicate matches. Text steps use
  ForceReply, which is required for group chats with privacy mode enabled.
- Telegram texts are localized via Spring MessageSource. Russian is the base locale; additional locales can be added by adding telegram/messages_<locale>.properties.
- Commands received in group chats may include an @botname suffix; the handler strips it only when it matches the configured bot username case-insensitively, otherwise the command is ignored.
- TelegramCommandHandler.handle receives chatId for audit logging. Notification routing to specific chats based on chatId (for MatchCreatedEvent, MatchCancelledEvent, SquadCreatedEvent, etc.) is not yet implemented; this is the planned use of chatId.

## Persistence

PostgreSQL 16, one database for now.

Schema is managed by Flyway; migrations live in src/main/resources/db/migration. The `players`,
`matches`, `ratings`, `squads`, `squad_team_a_players`, `squad_team_b_players`, `attendances`,
and `guests` tables are created by Flyway (`V1__create_player_table.sql`,
`V2__create_matches_table.sql`, `V4__create_ratings_table.sql`, `V5__create_squads_tables.sql`,
`V6__create_attendance_tables.sql`, `V7__attendance_constraints.sql`,
`V8__guests_case_insensitive_unique.sql`; V7 adds the `match_id` foreign keys with
`ON DELETE CASCADE` and the initial guest uniqueness constraint, and V8 replaces that constraint
with the case-insensitive unique index `uq_guests_match_inviter_name_lower` on `lower(name)`).

Hibernate ddl-auto must not be used as the schema source of truth.

Each module owns its tables. Cross-module references use IDs and domain events, not direct JPA
relationships between module-owned entities.

Sharding is intentionally deferred. A single PostgreSQL instance is sufficient for the current
scale; sharding, read replicas, and partitioning are future options.

## Domain events

Public events live in the module root package (for example PlayerCreatedEvent).
`MatchCreatedEvent` and `MatchCancelledEvent` are public events in `com.footballsquad.match`.
`RatingSubmittedEvent` and `RatingUpdatedEvent` are public events in `com.footballsquad.rating`
and include `raterId`. `SquadCreatedEvent` is a public event in `com.footballsquad.squad` and is
published after commit.

Listeners should use @ApplicationModuleListener so that event handling runs after transaction
commit and does not depend on rollback timing.

Module-level tests use @ApplicationModuleTest and Spring Modulith Scenario to assert that
events are published.

## Testing

Unit tests for domain types do not require Spring context or Docker (for example PlayerTest).

Module and integration tests use @ApplicationModuleTest / Spring Boot tests with Testcontainers
PostgreSQL via @ServiceConnection.

ModularityTest calls ApplicationModules.of(FootballSquadManagerApplication.class).verify() and
must stay green.

## Deployment topology (current)

Local development: compose.yaml starts PostgreSQL 16 on a fixed loopback host port 127.0.0.1:5432:5432.
Credentials come from .env (POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD), which is
gitignored. The application can be run locally with Maven or from the IDE.

CI: .github/workflows/ci.yml runs mvn -B verify on Ubuntu and publishes the Docker image to
GHCR on pushes to main.

CD: .github/workflows/deploy.yml runs after successful CI on main via workflow_run on a
self-hosted Windows runner. It pulls the GHCR image and runs docker-compose.deploy.yml
(PostgreSQL with a persistent volume, application on port 8080). The deployment compose file
does not publish the PostgreSQL port to the host. The deploy compose file passes through
TELEGRAM_BOT_* variables with TELEGRAM_BOT_ENABLED=false default, so the deployed app starts
even without Telegram configuration.

External access: the local deployment is exposed through Tailscale Funnel over HTTPS.

AI PR review: .github/workflows/pr-review.yml sends PR diffs to OpenCode external models and
posts the review as a PR comment.

## Planned infrastructure

k3d-based local Kubernetes deployment.

S3-compatible object storage (RustFS locally) for video storage.

Sharding / virtual shard routing.

Automated PostgreSQL backups.

Module-aware Flyway migration layout, if migration volume justifies it.