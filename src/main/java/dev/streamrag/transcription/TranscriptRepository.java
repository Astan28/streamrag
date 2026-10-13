package dev.streamrag.transcription;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class TranscriptRepository {

	private final JdbcClient jdbc;

	TranscriptRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional
	public void insert(UUID streamId, List<TranscriptFragment> fragments) {
		for (TranscriptFragment fragment : fragments) {
			jdbc.sql("""
					INSERT INTO transcript_segments (stream_id, start_ms, end_ms, text)
					VALUES (:streamId, :startMs, :endMs, :text)
					""")
					.param("streamId", streamId)
					.param("startMs", fragment.startMs())
					.param("endMs", fragment.endMs())
					.param("text", fragment.text())
					.update();
		}
	}
}
