package dev.streamrag.indexing;

import java.util.List;
import java.util.UUID;

import dev.streamrag.transcription.TranscriptFragment;
import dev.streamrag.transcription.TranscriptSink;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

/** Makes the transcript of one stream searchable while the stream is still running. */
class StreamIndexing implements TranscriptSink {

	private static final Logger log = LoggerFactory.getLogger(StreamIndexing.class);

	private final UUID streamId;
	private final EmbeddingModel embeddings;
	private final ChunkRepository repository;
	private final Chunker chunker = new Chunker();

	StreamIndexing(UUID streamId, EmbeddingModel embeddings, ChunkRepository repository) {
		this.streamId = streamId;
		this.embeddings = embeddings;
		this.repository = repository;
	}

	@Override
	public void accept(List<TranscriptFragment> fragments, long transcribedUntilMs) {
		for (TranscriptFragment fragment : fragments) {
			chunker.add(fragment).forEach(this::index);
		}
		chunker.advanceTo(transcribedUntilMs).ifPresent(this::index);
	}

	@Override
	public void finish() {
		chunker.finish().ifPresent(this::index);
	}

	/** Spring AI retries the call; a chunk that still fails is skipped instead of stopping the stream. */
	private void index(Chunk chunk) {
		try {
			repository.save(streamId, chunk, embeddings.embed(chunk.text()));
			log.info("Stream {}: indexed chunk {} ({}-{} ms)", streamId, chunk.index(), chunk.startMs(),
					chunk.endMs());
		} catch (RuntimeException e) {
			log.error("Stream {}: chunk {} ({}-{} ms) skipped", streamId, chunk.index(), chunk.startMs(),
					chunk.endMs(), e);
		}
	}

	@Component
	static class Factory implements TranscriptSink.Factory {

		private final EmbeddingModel embeddings;
		private final ChunkRepository repository;

		Factory(EmbeddingModel embeddings, ChunkRepository repository) {
			this.embeddings = embeddings;
			this.repository = repository;
		}

		@Override
		public TranscriptSink open(UUID streamId) {
			return new StreamIndexing(streamId, embeddings, repository);
		}
	}
}
