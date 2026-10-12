package dev.streamrag.stream;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class StreamService {

	private static final Logger log = LoggerFactory.getLogger(StreamService.class);

	private final MediaFiles mediaFiles;
	private final HlsFiles hlsFiles;
	private final HlsTranscoder transcoder;
	private final StreamRepository repository;

	StreamService(MediaFiles mediaFiles, HlsFiles hlsFiles, HlsTranscoder transcoder, StreamRepository repository) {
		this.mediaFiles = mediaFiles;
		this.hlsFiles = hlsFiles;
		this.transcoder = transcoder;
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

	UUID start(String fileName) {
		Path input = mediaFiles.resolve(fileName);
		UUID id = UUID.randomUUID();
		repository.insert(id, fileName);
		try {
			Path outputDir = Files.createDirectories(hlsFiles.directory(id));
			transcoder.start(input, outputDir, exitCode -> repository.updateStatus(id,
					exitCode == 0 ? StreamStatus.COMPLETED : StreamStatus.FAILED));
		} catch (IOException e) {
			repository.updateStatus(id, StreamStatus.FAILED);
			throw new UncheckedIOException("Could not start stream " + id, e);
		}
		return id;
	}

	StreamInfo get(UUID id) {
		return repository.find(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown stream: " + id));
	}
}
