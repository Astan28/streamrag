package dev.streamrag.indexing;

import java.util.Arrays;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChunkRepository {

	private final JdbcClient jdbc;

	ChunkRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Storing a chunk with the same index again replaces it. */
	void save(UUID streamId, Chunk chunk, float[] embedding) {
		jdbc.sql("""
				INSERT INTO chunks (stream_id, chunk_index, start_ms, end_ms, text, embedding)
				VALUES (:streamId, :index, :startMs, :endMs, :text, CAST(:embedding AS vector))
				ON CONFLICT (stream_id, chunk_index) DO UPDATE
				SET start_ms = EXCLUDED.start_ms,
				    end_ms = EXCLUDED.end_ms,
				    text = EXCLUDED.text,
				    embedding = EXCLUDED.embedding,
				    indexed_at = now()
				""")
				.param("streamId", streamId)
				.param("index", chunk.index())
				.param("startMs", chunk.startMs())
				.param("endMs", chunk.endMs())
				.param("text", chunk.text())
				.param("embedding", Arrays.toString(embedding))
				.update();
	}
}
