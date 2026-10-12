package dev.streamrag.stream;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Path variables only match a UUID and generated file names, so they cannot escape the HLS folder. */
@RestController
@RequestMapping("/hls/{id}")
class HlsController {

	private static final MediaType PLAYLIST_TYPE = MediaType.parseMediaType("application/vnd.apple.mpegurl");
	private static final MediaType SEGMENT_TYPE = MediaType.parseMediaType("video/mp2t");

	private final HlsFiles hlsFiles;

	HlsController(HlsFiles hlsFiles) {
		this.hlsFiles = hlsFiles;
	}

	/** Read in one go, because FFmpeg replaces this file while the stream is running. */
	@GetMapping("/" + HlsFiles.PLAYLIST)
	ResponseEntity<byte[]> playlist(@PathVariable UUID id) throws IOException {
		try {
			byte[] body = Files.readAllBytes(hlsFiles.directory(id).resolve(HlsFiles.PLAYLIST));
			return ResponseEntity.ok().contentType(PLAYLIST_TYPE).cacheControl(CacheControl.noStore()).body(body);
		} catch (NoSuchFileException e) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Playlist is not available");
		}
	}

	@GetMapping("/{segment:segment_\\d+\\.ts}")
	ResponseEntity<Resource> segment(@PathVariable UUID id, @PathVariable String segment) {
		Path file = hlsFiles.directory(id).resolve(segment);
		if (!Files.isRegularFile(file)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Segment is not available");
		}
		return ResponseEntity.ok()
				.contentType(SEGMENT_TYPE)
				.cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
				.body(new FileSystemResource(file));
	}
}
