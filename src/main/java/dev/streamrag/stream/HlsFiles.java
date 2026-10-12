package dev.streamrag.stream;

import java.nio.file.Path;
import java.util.UUID;

import dev.streamrag.config.StreamProperties;
import org.springframework.stereotype.Component;

/** Naming and location of generated HLS files. */
@Component
class HlsFiles {

	static final String PLAYLIST = "index.m3u8";
	static final String SEGMENT_TEMPLATE = "segment_%05d.ts";

	private final Path hlsDir;

	HlsFiles(StreamProperties properties) {
		this.hlsDir = properties.hlsDir().toAbsolutePath().normalize();
	}

	Path directory(UUID streamId) {
		return hlsDir.resolve(streamId.toString());
	}
}
