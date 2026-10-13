package dev.streamrag.stream;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class StreamRepository {

	private final JdbcClient jdbc;

	StreamRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	void insert(UUID id, String fileName) {
		jdbc.sql("INSERT INTO streams (id, file_name, status) VALUES (:id, :fileName, :status)")
				.param("id", id)
				.param("fileName", fileName)
				.param("status", StreamStatus.PROCESSING.name())
				.update();
	}

	void updateStatus(UUID id, StreamStatus status) {
		jdbc.sql("UPDATE streams SET status = :status WHERE id = :id")
				.param("id", id)
				.param("status", status.name())
				.update();
	}

	int failUnfinished() {
		return jdbc.sql("UPDATE streams SET status = 'FAILED' WHERE status = 'PROCESSING'").update();
	}

	Optional<UUID> findActive() {
		return jdbc.sql("SELECT id FROM streams WHERE status = 'PROCESSING'").query(UUID.class).optional();
	}

	Optional<StreamInfo> find(UUID id) {
		return jdbc.sql("""
				SELECT s.status,
				       COALESCE((SELECT max(c.end_ms) FROM chunks c WHERE c.stream_id = s.id), 0) AS indexed_until_ms
				FROM streams s
				WHERE s.id = :id
				""")
				.param("id", id)
				.query(StreamInfo.class)
				.optional();
	}
}
