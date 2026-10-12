package dev.streamrag.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import dev.streamrag.config.StreamProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

class MediaFilesTests {

	@TempDir
	Path temp;

	Path media;
	MediaFiles mediaFiles;

	@BeforeEach
	void setUp() throws IOException {
		media = Files.createDirectory(temp.resolve("media"));
		Files.createFile(temp.resolve("secret.mp4"));
		mediaFiles = new MediaFiles(new StreamProperties(media, temp.resolve("hls"), "ffmpeg"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"lecture.mp4", "Wykład 1 (część 2).mp4", "2026-01-01 12-00-00.mp4"})
	void resolvesFilesInMediaFolder(String name) throws IOException {
		Path file = Files.createFile(media.resolve(name));

		assertThat(mediaFiles.resolve(name)).isEqualTo(file.toRealPath());
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"../secret.mp4", "..\\secret.mp4", "/etc/passwd", "C:\\secret.mp4", "a/../../secret.mp4",
			"..", "-i.mp4", "lecture.txt", "lecture.mp4\n", "http://example.com/a.mp4"})
	void rejectsUnsafeNames(String name) {
		assertThatExceptionOfType(ResponseStatusException.class)
				.isThrownBy(() -> mediaFiles.resolve(name))
				.matches(e -> e.getStatusCode().value() == 400);
	}

	@Test
	void reportsMissingFile() {
		assertThatExceptionOfType(ResponseStatusException.class)
				.isThrownBy(() -> mediaFiles.resolve("missing.mp4"))
				.matches(e -> e.getStatusCode().value() == 404);
	}
}
