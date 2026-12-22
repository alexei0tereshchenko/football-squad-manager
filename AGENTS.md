# AGENTS.md

## Project state
- Spring Boot 4.2.0-SNAPSHOT / Java 21 Maven project, currently a minimal skeleton: one `@SpringBootApplication` and a context-load test.
- The modules described in `README.md` / `ARCHITECTURE.md` (`telegram`, `match`, `squad`, `rating`, `player`, `storage`, `sharding`, `shared`) are planned, not yet in `src/`. Do not assume those packages exist.
- There are no Flyway migrations yet (`src/main/resources/db/migration` is absent).
- `pom.xml` parent is a snapshot; the `spring-snapshots` repository in `pom.xml` is required for builds.

## Commands
- Full CI verification (run before finishing): `./mvnw -B verify` (Windows: `.\mvnw.cmd -B verify`).
- Single test: `./mvnw test -Dtest=FootballSquadManagerApplicationTests` or `-Dtest=Class#method`.
- Build jar without tests: `./mvnw -B package -DskipTests` (matches `Dockerfile`).
- Run locally with Testcontainers DB: `./mvnw spring-boot:test-run` or run `TestFootballSquadManagerApplication`.

## Testing / runtime prerequisites
- Tests are Spring Boot integration tests and require Docker: `TestcontainersConfiguration` starts `postgres:16` via `@ServiceConnection`.
- `spring-boot-docker-compose` is on the runtime classpath, so `spring-boot:run` may start `compose.yaml` and requires Docker plus `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` env vars. `.env` is gitignored.
- Testcontainers config is imported per test class with `@Import(TestcontainersConfiguration.class)`; add this to new integration tests.

## Naming and packaging quirks
- Artifact and Spring app name use the intentional-looking spelling `football-squad-manager` in `pom.xml` and `application.properties`; do not "fix" it casually.
- Base package: `com.footballsquad`.

## CI/CD
- `.github/workflows/ci.yml`: on PR/push to `main`, runs `mvn -B verify` on Ubuntu, then builds/pushes `ghcr.io/<repo>:latest` and `:<sha>` only on push to `main`.
- `.github/workflows/deploy.yml`: self-hosted Windows runner, hardcodes checkout/deploy at `D:\projects\football-squad-manager`, pulls `ghcr.io/alexei0tereshchenko/football-squad-manager:latest` via `docker-compose.deploy.yml` (Postgres 16 persisted volume, app on port 8080).
- `compose.yaml` (local dev) exposes Postgres on port 5432 without a fixed host port; `docker-compose.deploy.yml` is the deployment file and mounts a persistent volume.
