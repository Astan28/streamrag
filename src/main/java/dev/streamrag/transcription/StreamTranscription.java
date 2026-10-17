package dev.streamrag.transcription;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import dev.streamrag.config.TranscriptionProperties;
import dev.streamrag.stream.HlsSegment;
import dev.streamrag.stream.SegmentSink;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Turns the segments of one stream into stored transcript fragments, window by window. */
class StreamTranscription implements SegmentSink {

	private static final Logger log = LoggerFactory.getLogger(StreamTranscription.class);
	private static final int MAX_ATTEMPTS = 3;

	private final UUID streamId;
	private final Path segmentDir;
	private final AudioExtractor audio;
	private final Transcriber transcriber;
	private final TranscriptRepository repository;
	private final TranscriptSink sink;
	private final Duration retryDelay;
	private final WindowAssembler windows = new WindowAssembler();
	private final WindowStitcher stitcher = new WindowStitcher();

	StreamTranscription(UUID streamId, Path segmentDir, AudioExtractor audio, Transcriber transcriber,
			TranscriptRepository repository, TranscriptSink sink, Duration retryDelay) {
		this.streamId = streamId;
		this.segmentDir = segmentDir;
		this.audio = audio;
		this.transcriber = transcriber;
		this.repository = repository;
		this.sink = sink;
		this.retryDelay = retryDelay;
	}

	@Override
	public void accept(HlsSegment segment) throws InterruptedException {
		var window = windows.add(segment);
		if (window.isPresent()) {
			process(window.get());
		}
	}

	@Override
	public void finish() throws InterruptedException {
		var window = windows.finish();
		if (window.isPresent()) {
			process(window.get());
		}
		sink.finish();
	}

	private void process(AudioWindow window) throws InterruptedException {
		List<TranscriptFragment> heard = transcribe(window).stream()
				.map(fragment -> fragment.shiftedBy(window.startMs()))
				.filter(fragment -> !fragment.text().isBlank())
				.toList();
		List<TranscriptFragment> fragments = stitcher.newPart(heard).stream().filter(window::owns).toList();
		repository.insert(streamId, fragments);
		stitcher.stored(fragments);
		log.info("Stream {}: window {}-{} ms gave {} fragment(s)", streamId, window.startMs(), window.endMs(),
				fragments.size());
		sink.accept(fragments, Math.min(window.ownedUntilMs(), window.endMs()));
	}

	/** A window that keeps failing leaves a gap in the transcript instead of stopping the stream. */
	private List<TranscriptFragment> transcribe(AudioWindow window) throws InterruptedException {
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			try {
				return transcriber.transcribe(audio.extractWav(segmentDir, window.segments()));
			} catch (InterruptedException e) {
				throw e;
			} catch (Exception e) {
				log.warn("Stream {}: window {}-{} ms, attempt {}/{} failed", streamId, window.startMs(),
						window.endMs(), attempt, MAX_ATTEMPTS, e);
			}
			if (attempt < MAX_ATTEMPTS) {
				Thread.sleep(retryDelay);
			}
		}
		log.error("Stream {}: window {}-{} ms skipped", streamId, window.startMs(), window.endMs());
		return List.of();
	}

	@Component
	static class Factory implements SegmentSink.Factory {

		private final AudioExtractor audio;
		private final Transcriber transcriber;
		private final TranscriptRepository repository;
		private final TranscriptSink.Factory sinks;
		private final TranscriptionProperties properties;

		Factory(AudioExtractor audio, Transcriber transcriber, TranscriptRepository repository,
				TranscriptSink.Factory sinks, TranscriptionProperties properties) {
			this.audio = audio;
			this.transcriber = transcriber;
			this.repository = repository;
			this.sinks = sinks;
			this.properties = properties;
		}

		@Override
		public SegmentSink open(UUID streamId, Path segmentDir) {
			return new StreamTranscription(streamId, segmentDir, audio, transcriber, repository,
					sinks.open(streamId), properties.retryDelay());
		}
	}
}
