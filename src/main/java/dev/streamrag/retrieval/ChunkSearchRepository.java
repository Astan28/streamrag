package dev.streamrag.retrieval;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChunkSearchRepository {

	private final JdbcClient jdbc;

	ChunkSearchRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<RetrievedChunk> byVector(UUID streamId, float[] embedding, int limit) {
		return jdbc.sql("""
				SELECT id, start_ms, end_ms, text
				FROM chunks
				WHERE stream_id = :streamId
				ORDER BY embedding <=> CAST(:embedding AS vector)
				LIMIT :limit
				""")
				.param("streamId", streamId)
				.param("embedding", Arrays.toString(embedding))
				.param("limit", limit)
				.query(RetrievedChunk.class)
				.list();
	}

	/** @param tsquery built by {@link KeywordQuery} */
	List<RetrievedChunk> byKeywords(UUID streamId, String tsquery, int limit) {
		return jdbc.sql("""
				SELECT c.id, c.start_ms, c.end_ms, c.text
				FROM chunks c, to_tsquery('simple', :tsquery) query
				WHERE c.stream_id = :streamId AND c.tsv @@ query
				ORDER BY ts_rank(c.tsv, query) DESC, c.chunk_index
				LIMIT :limit
				""")
				.param("streamId", streamId)
				.param("tsquery", tsquery)
				.param("limit", limit)
				.query(RetrievedChunk.class)
				.list();
	}
}
