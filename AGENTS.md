# AGENTS.md

## Project state
- Spring Boot 4.2.0-SNAPSHOT / Java 21 Maven project.
- Base package: `com.footballsquad`.
- The `player`, `match`, `rating`, `squad`, and `attendance` modules are implemented. The `player` module is implemented under `com.footballsquad.player` (public API: `Player`, `CreatePlayerCommand`, `PlayerService`, `PlayerCreatedEvent`, `DuplicateTelegramUsernameException`; internal: `PlayerEntity`, `PlayerRepository`). The `match` module is implemented under `com.footballsquad.match` (public API: `Match`, `MatchStatus`, `CreateMatchCommand`, `MatchService`, `MatchCreatedEvent`, `MatchCancelledEvent`, `MatchNotFoundException`; internal: `MatchEntity`, `MatchRepository`). The `rating` module is implemented under `com.footballsquad.rating` (public API: `Rating`, `CreateRatingCommand`, `RatingService`, `RatingSubmittedEvent`, `RatingUpdatedEvent`, `CannotRateCancelledMatchException`; internal: `RatingEntity`, `RatingRepository`). The `squad` module is implemented under `com.footballsquad.squad` (public API: `Squad`, `CreateSquadCommand`, `TeamBalancer`, `SquadService`, `SquadCreatedEvent`, `SquadAlreadyExistsException`, `CannotCreateSquadForCancelledMatchException`, `SquadExceedsMatchCapacityException`, `SquadPersistenceException`; internal: `SquadEntity`, `SquadRepository`). The `attendance` module is implemented under `com.footballsquad.attendance` (public API: `Attendance`, `AttendanceStatus`, `Guest`, `VoteCommand`, `AddGuestCommand`, `AttendanceService`, `AttendanceChangedEvent`, `GuestAddedEvent`, `GuestRemovedEvent`, `CannotVoteOnCancelledMatchException`, `CannotAddGuestToCancelledMatchException`, `CannotRemoveGuestFromCancelledMatchException`, `DuplicateGuestException`, `AttendancePersistenceException`, `GuestNotFoundException`; internal: `AttendanceEntity`, `AttendanceRepository`, `AttendanceUpsertRepository`, `AttendanceUpsertRepositoryImpl`, `GuestEntity`, `GuestRepository`). The `telegram` module is partially implemented under `com.footballsquad.telegram` as an inbound adapter. It has no public API of its own; adapter classes (`TelegramBot`, `TelegramCommandHandler`, `TelegramWizard`, `TelegramMessageSender`, `TelegramCommandParser`, `TelegramDraftCleanupScheduler`, `TelegramLocale`, `TelegramMessagesConfiguration`, `TelegramAuthorization`) live in `com.footballsquad.telegram.internal` and implement long polling with `/start` and `/create_match` commands. Planned modules described in `README.md` / `ARCHITECTURE.md` (`storage`, `sharding`, `shared`) are not yet in `src/`. Do not assume those packages exist.
- Flyway is configured; migrations live in `src/main/resources/db/migration` and include the `players`, `matches`, `event_publication`, `ratings`, `squads`, `squad_team_a_players`, `squad_team_b_players`, `attendances`, and `guests` tables (`V1__create_player_table.sql`, `V2__create_matches_table.sql`, `V3__create_event_publication_table.sql`, `V4__create_ratings_table.sql`, `V5__create_squads_tables.sql`, `V6__create_attendance_tables.sql`, `V7__attendance_constraints.sql`, `V8__guests_case_insensitive_unique.sql`). Attendance/guest `match_id` columns have `ON DELETE CASCADE` FKs to `matches`; guest uniqueness is case-insensitive via the unique index `uq_guests_match_inviter_name_lower` on `(match_id, inviter_player_id, lower(name))` (legacy `uq_guests_match_inviter_name` is still recognized by duplicate detection), and duplicate guest insertions are translated to `DuplicateGuestException`. Player references (`player_id`, `inviter_player_id`) have no FK constraints and are intentionally unvalidated by attendance (tests use random player UUIDs).
- `pom.xml` parent is a snapshot; the `spring-snapshots` repository in `pom.xml` is required for builds.

## Architecture rules
- Follow Spring Modulith boundaries: public API in the module root package, implementation details in `<module>.internal`.
- Other modules may depend only on public types in the module root or on domain events; never reference `<module>.internal` from outside the module.
- `rating` depends on the public `match` API (`MatchService`, `MatchStatus`, `MatchNotFoundException`); it must not reference `com.footballsquad.match.internal`.
- `squad` depends on the public `match` API (`MatchService`, `MatchStatus`, `MatchNotFoundException`) and public `rating` API (`RatingService`); it must not reference `com.footballsquad.match.internal` or `com.footballsquad.rating.internal`.
- `attendance` depends only on the public `match` API (`MatchService`, `MatchStatus`, `MatchNotFoundException`); it must not depend on `player` or `telegram`, and must not reference `com.footballsquad.match.internal`.
- `telegram` is an inbound adapter with no public API of its own; its adapter classes live in `com.footballsquad.telegram.internal`, and other modules must not depend on it. It depends only on the public `match` API (`MatchService`, `CreateMatchCommand`, `Match`, `MatchStatus`) today, and later other public module APIs; it must never reference other modules' `*.internal` packages.
- `ModularityTests` must stay green (`ApplicationModules.of(FootballSquadManagerApplication.class).verify()`).
- Do not use `@Modulithic(sharedModules = ...)` to bypass module boundaries; depend on public module API or domain events instead.

## Concurrency and unique constraints
- Any service method that does find-then-insert/update on a unique key must handle the unique-constraint race explicitly.
- Do not leak raw `DataIntegrityViolationException` to callers.
- Acceptable patterns:
  - pre-check + flush + catch the specific constraint violation and translate it to a domain exception;
  - retry as an update in a new transaction;
  - use a database-level upsert (`INSERT ... ON CONFLICT ... DO UPDATE`) when the operation is idempotent.
- Existing examples: `PlayerService` (duplicate Telegram username, translated from the unique-constraint race to `DuplicateTelegramUsernameException`), `RatingService` (upsert by `(matchId, playerId, raterId)`), `AttendanceService` (upsert-only vote path by `(matchId, playerId)` via `AttendanceUpsertRepository`, no read-then-write; duplicate guest translated to `DuplicateGuestException`, other integrity failures wrapped in `AttendancePersistenceException`), and `SquadService` (one squad per match, translated from the `uq_squads_match_id` unique-constraint race to `SquadAlreadyExistsException`).
- `match` exposes `MatchService.lockById` (pessimistic write lock on the match row). `AttendanceService` write paths use `lockById` so concurrent attendance writes serialize against `MatchService.cancel`, which also locks the row; attendance read paths use unlocked `MatchService.findById`. Guest uniqueness violations translate to `DuplicateGuestException`; other attendance persistence integrity failures translate to `AttendancePersistenceException`.

## Commands
- Full CI verification (run before finishing): `./mvnw -B verify` (Windows: `.\mvnw.cmd -B verify`).
- Single test: `./mvnw test -Dtest=PlayerTest` or `-Dtest=Class#method`.
- Build jar without tests: `./mvnw -B package -DskipTests` (matches `Dockerfile`).
- Run locally with Testcontainers DB: `./mvnw spring-boot:test-run` or run `TestFootballSquadManagerApplication`.

## Testing / runtime prerequisites
- Tests are Spring Boot integration tests and require Docker: `TestcontainersConfiguration` starts `postgres:16` via `@ServiceConnection`.
- Use `@ApplicationModuleTest` for module-level tests; use `Scenario` from Spring Modulith to assert published domain events.
- Unit tests for domain types (for example `PlayerTest`) must not require Spring context or Docker.
- `spring-boot-docker-compose` is on the runtime classpath, so `spring-boot:run` may start `compose.yaml` and requires Docker plus `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` env vars. `.env` is gitignored.
- Datasource settings are not defined in `application.properties`: local runs rely on Spring Boot Docker Compose, deployment supplies `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`, and tests use Testcontainers `@ServiceConnection`.
- Testcontainers config is imported per test class with `@Import(TestcontainersConfiguration.class)`; reuse the public `TestcontainersConfiguration` instead of starting new containers. `DatabaseCleanupExtension` dynamically truncates all public base tables except `flyway_schema_history` between tests via JUnit extension auto-detection.
- Telegram usernames are unique (`V1__create_player_table.sql`, multiple `NULL`s allowed); duplicates are rejected by `PlayerService` and translated from unique-constraint race failures to `DuplicateTelegramUsernameException`.
- `PlayerCreatedEvent` is published only after commit; `PlayerService.create` is transactional.
- Telegram bot startup is controlled by the `telegram.bot.enabled` property (default false). The bot is opt-in; integration tests run with the bot disabled. `TelegramWizard` (and its in-memory draft map) is gated by the same property. All schedulers in `com.footballsquad.telegram.internal` (including `TelegramDraftCleanupScheduler` and `TelegramMatchReminderScheduler`) and the `TelegramSchedulingConfiguration` (`@EnableScheduling`) require both `telegram.bot.enabled=true` and `telegram.scheduling.enabled=true` (scheduling default true), so tests with the bot disabled create no scheduler threads. The cleanup scheduler uses a dedicated single-thread daemon `ScheduledExecutorService` without requiring global `@EnableScheduling`. The bot token and username come from `telegram.bot.token` / `telegram.bot.username` (env `TELEGRAM_BOT_KEY`, `TELEGRAM_BOT_USERNAME`).
- Telegram bot texts live in src/main/resources/telegram/messages.properties (Russian base) and are resolved via a module-scoped telegramMessageSource bean.
- Telegram messages use Java/Properties Unicode escapes (\uXXXX) for emoji characters; do not put raw emojis in source/properties.
- TelegramAuthorization is fail-closed: bot cannot start without either a whitelist or telegram.bot.allow-all=true. Malformed whitelist entries fail startup; empty/whitespace-only entries between commas are ignored.
- `/create_match` without arguments starts the interactive wizard; `/create_match` with arguments uses the one-shot parser. Wizard state is in-memory, keyed by (chatId, userId), with a 30-minute TTL. Concurrent updates to a single draft are synchronized; confirm is atomic to prevent duplicate matches. Text inputs use ForceReply, which is required for group chats with privacy mode enabled.

## Test execution
- Always run tests with the exact command from `AGENTS.md`: `./mvnw -B verify` (Windows: `.\mvnw.cmd -B verify`).
- Do not pass ad-hoc JVM flags such as `-DargLine=...` or `-Xmx...` on the command line. JVM/test memory settings live in `pom.xml` (maven-surefire-plugin configuration).
- If the host has insufficient memory, reduce `forkCount`/enable `reuseForks` in `pom.xml` or report the problem — do not override `argLine` from the CLI.

## Testing and agent discipline
- After any change run `.\mvnw.cmd -q -DskipTests compile` first, then the narrowest relevant `-Dtest=...` subset. Run full `.\mvnw.cmd -B verify` only once at the end of the task.
- Never run multiple Maven processes concurrently. Do not run `docker compose up/down/restart` or touch the user's running containers; tests use Testcontainers only.
- If a test JVM crashes with hs_err/OOM or infrastructure failure, stop and report the exact error. Do not modify production code or tests to work around OOM.
- If tests cannot pass because of infrastructure, revert partial changes for the current prompt instead of leaving a broken working tree.
- Always reuse the shared `TestcontainersConfiguration` (one static PostgreSQL container per test JVM); do not start containers per test or per Spring context.
- Do not add `src/test/resources/application.properties` shadow; use `@TestPropertySource` or surefire system properties.

## Naming and packaging quirks
- Artifact and Spring app name use the intentional-looking spelling `football-squad-manager` in `pom.xml` and `application.properties`; do not "fix" it casually.

## Local development
- Local PostgreSQL is started via `docker compose` (`compose.yaml`) and is intentionally mapped to a fixed loopback host port: `127.0.0.1:5432:5432`.
- Do not change this to an ephemeral host port or expose it on all interfaces; local tooling and developers rely on `127.0.0.1:5432`.
- Database credentials are provided via `.env` (`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`); never hardcode credentials in `compose.yaml` or source code. The main `application.properties` contains no datasource defaults.
- Tests use Testcontainers with `@ServiceConnection` and must not depend on the host-mapped Postgres port.

## CI/CD
- `.github/workflows/ci.yml`: on PR/push to `main`, runs `mvn -B verify` on Ubuntu, then builds/pushes `ghcr.io/<repo>:latest` and `:<sha>` only on push to `main`.
- `.github/workflows/deploy.yml`: runs on `workflow_run` after successful CI on `main`; self-hosted Windows runner, hardcodes deploy at `D:\projects\football-squad-manager`, pulls `ghcr.io/alexei0tereshchenko/football-squad-manager:latest` via `docker-compose.deploy.yml` (Postgres 16 persisted volume, app on port 8080).
- `.github/workflows/pr-review.yml`: runs OpenCode AI review on pull requests and posts the result as a PR comment.
- `docker-compose.deploy.yml` is the deployment file and mounts a persistent volume; it must not publish the Postgres port to the host.

## Security and external services
- The AI PR review workflow (`.github/workflows/pr-review.yml`) sends pull request diffs to OpenCode external models for automated review.
- This is an accepted trade-off for this public pet project: do not put secrets, credentials, tokens, or sensitive personal data into commits, PR diffs, or comments.
- Keep `GITHUB_TOKEN` permissions minimal in workflows; do not switch PR review to `pull_request_target` with checkout of untrusted code.
- Pin external CLI/tool versions in CI (for example, `@opencode/cli@2.6.7`) instead of using `@latest`.