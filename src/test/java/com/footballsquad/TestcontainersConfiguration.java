package com.footballsquad;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	private static final Duration JDBC_READY_TIMEOUT = Duration.ofSeconds(60);
	private static final long JDBC_READY_RETRY_INTERVAL_MS = 500;

	private static final PostgreSQLContainer POSTGRES =
		new PostgreSQLContainer(DockerImageName.parse("postgres:16")) {
			@Override
			public void close() {
				// Keep the shared container alive across Spring test contexts.
				// Ryuk removes it when the test JVM exits.
			}
		}
			.withStartupTimeout(Duration.ofMinutes(3))
			.waitingFor(new WaitAllStrategy()
				.withStrategy(Wait.forLogMessage(
					".*database system is ready to accept connections.*\\s", 2))
				.withStrategy(Wait.forListeningPort()));

	static {
		POSTGRES.start();
		waitUntilJdbcReachable(POSTGRES, JDBC_READY_TIMEOUT);
	}

	@Bean(destroyMethod = "")
	@ServiceConnection
	public PostgreSQLContainer postgresContainer() {
		return POSTGRES;
	}

	private static void waitUntilJdbcReachable(
			PostgreSQLContainer container,
			Duration timeout) {
		var deadline = System.nanoTime() + timeout.toNanos();
		SQLException lastFailure = null;
		while (true) {
			try (var connection = DriverManager.getConnection(
					container.getJdbcUrl(),
					container.getUsername(),
					container.getPassword())) {
				return;
			} catch (SQLException exception) {
				lastFailure = exception;
			}
			var remainingNanos = deadline - System.nanoTime();
			if (remainingNanos <= 0) {
				throw new IllegalStateException(
						"PostgreSQL container did not become reachable via JDBC within "
								+ timeout,
						lastFailure);
			}
			try {
				Thread.sleep(Math.min(
						JDBC_READY_RETRY_INTERVAL_MS,
						TimeUnit.NANOSECONDS.toMillis(remainingNanos)));
			} catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(
						"Interrupted while waiting for PostgreSQL to become reachable",
						exception);
			}
		}
	}

}
