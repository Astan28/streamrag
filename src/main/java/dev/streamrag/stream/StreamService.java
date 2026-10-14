package dev.streamrag.stream;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StreamService {

	private static final Logger log = LoggerFactory.getLogger(StreamService.class);
	private static final Duration POLL_INTERVAL = Duration.ofSeconds(1);

	private final MediaFiles mediaFiles;
	private final HlsFiles hlsFiles;
	private final HlsTranscoder transcoder;
	private final SegmentSink.Factory sinks;
	private final StreamRepository repository;
	// one thread is enough: the database allows a single active stream
	private final ExecutorService executor = Executors
			.newSingleThreadExecutor(Thread.ofPlatform().name("stream-processor").daemon().factory());

	StreamService(MediaFiles mediaFiles, HlsFiles hlsFiles, HlsTranscoder transcoder, SegmentSink.Factory sinks,
			StreamRepository repository) {
		this.mediaFiles = mediaFiles;
		this.hlsFiles = hlsFiles;
		this.transcoder = transcoder;
		this.sinks = sinks;
		this.repository = repository;
	}

	/** FFmpeg dies with the application, so whatever was in progress can no longer finish. */
	@PostConstruct
	void failInterruptedStreams() {
		int count = repository.failUnfinished();
		if (count > 0) {
			log.warn("Marked {} interrupted stream(s) as FAILED", count);
		}
	}

	@PreDestroy
	void stop() throws InterruptedException {
		executor.shutdownNow();
		executor.awaitTermination(3, TimeUnit.SECONDS);
	}

	UUID start(String fileName) {
		Path input = mediaFiles.resolve(fileName);
		UUID id = UUID.randomUUID();
		try {
			repository.insert(id, fileName);
		} catch (DuplicateKeyException e) {
			throw alreadyActive();
		}
		try {
			Path outputDir = Files.createDirectories(hlsFiles.directory(id));
			Process ffmpeg = transcoder.start(input, outputDir);
			executor.execute(() -> process(id, ffmpeg, outputDir));
		} catch (IOException e) {
			repository.updateStatus(id, StreamStatus.FAILED);
			throw new UncheckedIOException("Could not start stream " + id, e);
		}
		return id;
	}

	public StreamInfo get(UUID id) {
		return repository.find(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown stream: " + id));
	}

	private void process(UUID id, Process ffmpeg, Path outputDir) {
		StreamStatus result = StreamStatus.FAILED;
		try {
			var watcher = new HlsWatcher(outputDir.resolve(HlsFiles.PLAYLIST), POLL_INTERVAL);
			watcher.watch(ffmpeg::isAlive, sinks.open(id, outputDir));
			// a killed FFmpeg also closes the playlist, so the exit code decides
			int exitCode = ffmpeg.waitFor();
			if (exitCode == 0) {
				result = StreamStatus.COMPLETED;
			} else {
				log.error("Stream {}: FFmpeg exited with code {}", id, exitCode);
			}
		} catch (InterruptedException e) {
			// shutting down; the next start marks this stream as failed
			Thread.currentThread().interrupt();
			return;
		} catch (Exception e) {
			log.error("Stream {} failed", id, e);
			ffmpeg.destroy();
		}
		repository.updateStatus(id, result);
		log.info("Stream {} finished as {}", id, result);
	}

	private ResponseStatusException alreadyActive() {
		var exception = new ResponseStatusException(HttpStatus.CONFLICT, "Another stream is already running");
		repository.findActive().ifPresent(active -> exception.getBody().setProperty("streamId", active));
		return exception;
	}
}
