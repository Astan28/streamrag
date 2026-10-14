package dev.streamrag.retrieval;

import java.util.List;
import java.util.UUID;

import dev.streamrag.config.Embedder;
import dev.streamrag.config.ModelUnavailableException;
import org.springframework.stereotype.Service;

/** Finds the chunks of one stream that best match a question. */
@Service
public class RetrievalService {

	static final int CANDIDATES = 20;
	static final int RESULTS = 5;

	private final Embedder embedder;
	private final ChunkSearchRepository repository;

	RetrievalService(Embedder embedder, ChunkSearchRepository repository) {
		this.embedder = embedder;
		this.repository = repository;
	}

	public List<RetrievedChunk> search(UUID streamId, String question, SearchMode mode) {
		List<RetrievedChunk> ranking = switch (mode) {
			case VECTOR -> byVector(streamId, question);
			case FULL_TEXT -> byKeywords(streamId, question);
			case HYBRID -> ReciprocalRankFusion
					.fuse(List.of(byVector(streamId, question), byKeywords(streamId, question)));
		};
		return ranking.stream().limit(RESULTS).toList();
	}

	private List<RetrievedChunk> byVector(UUID streamId, String question) {
		return repository.byVector(streamId, embed(question), CANDIDATES);
	}

	private List<RetrievedChunk> byKeywords(UUID streamId, String question) {
		String query = KeywordQuery.from(question);
		return query.isEmpty() ? List.of() : repository.byKeywords(streamId, query, CANDIDATES);
	}

	private float[] embed(String question) {
		try {
			return embedder.embed(question);
		} catch (RuntimeException e) {
			throw new ModelUnavailableException("embedding", e);
		}
	}
}
