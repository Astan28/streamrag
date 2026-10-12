package dev.streamrag.stream;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.regex.Pattern;

import dev.streamrag.config.StreamProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Resolves user-supplied file names to files that really are inside the media folder. */
@Component
class MediaFiles {

	private static final Pattern SAFE_NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} ._()-]*\\.mp4");

	private final Path mediaDir;

	MediaFiles(StreamProperties properties) {
		this.mediaDir = properties.mediaDir();
	}

	Path resolve(String fileName) {
		if (fileName == null || !SAFE_NAME.matcher(fileName).matches()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"fileName must be a plain .mp4 file name without a path");
		}
		try {
			Path root = mediaDir.toRealPath();
			// toRealPath follows symlinks, so a link pointing outside the folder is rejected too
			Path file = root.resolve(fileName).toRealPath();
			if (file.startsWith(root) && Files.isRegularFile(file)) {
				return file;
			}
		} catch (NoSuchFileException e) {
			// reported below
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such file in the media folder: " + fileName);
	}
}
