package dev.streamrag.evaluation;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class EvaluationRepository {

	record Latency(long fragments, double medianSeconds, double p95Seconds) {
	}

	private final JdbcClient jdbc;

	EvaluationRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Optional<UUID> latestCompletedStream(String fileName) {
		return jdbc.sql("""
				SELECT id FROM streams
				WHERE file_name = :fileName AND status = 'COMPLETED'
				ORDER BY created_at DESC
				LIMIT 1
				""")
				.param("fileName", fileName)
				.query(UUID.class)
				.optional();
	}

	/**
	 * Time from the end of each spoken fragment to the moment the first chunk with that fragment was stored. FFmpeg
	 * reads the file in real time, so a fragment ending at {@code end_ms} is spoken at {@code created_at + end_ms}.
	 */
	Latency latency(UUID streamId) {
		return jdbc.sql("""
				WITH latencies AS (
				    SELECT EXTRACT(EPOCH FROM min(c.indexed_at) - s.created_at) - t.end_ms / 1000.0 AS seconds
				    FROM transcript_segments t
				    JOIN streams s ON s.id = t.stream_id
				    JOIN chunks c ON c.stream_id = t.stream_id AND c.start_ms <= t.start_ms AND c.end_ms >= t.end_ms
				    WHERE t.stream_id = :streamId
				    GROUP BY t.id, t.end_ms, s.created_at
				)
				SELECT count(*) AS fragments,
				       percentile_cont(0.5) WITHIN GROUP (ORDER BY seconds) AS median_seconds,
				       percentile_cont(0.95) WITHIN GROUP (ORDER BY seconds) AS p95_seconds
				FROM latencies
				""")
				.param("streamId", streamId)
				.query(Latency.class)
				.single();
	}
}
