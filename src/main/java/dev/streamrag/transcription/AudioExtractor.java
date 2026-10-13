package dev.streamrag.transcription;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import dev.streamrag.config.StreamProperties;
import dev.streamrag.stream.HlsSegment;
import org.springframework.stereotype.Component;

/** Joins segments into the format Whisper expects: 16 kHz mono PCM. */
@Component
class AudioExtractor {

	private static final int TIMEOUT_SECONDS = 30;

	private final String ffmpeg;

	AudioExtractor(StreamProperties properties) {
		this.ffmpeg = properties.ffmpeg();
	}

	byte[] extractWav(Path segmentDir, List<HlsSegment> segments) throws IOException, InterruptedException {
		// MPEG-TS files can be joined byte by byte, which is what the concat protocol does
		String input = segments.stream().map(HlsSegment::fileName).collect(Collectors.joining("|", "concat:", ""));
		// a file rather than a pipe, because FFmpeg must seek back to write the WAV length
		Path wav = Files.createTempFile("window", ".wav");
		try {
			Process process = new ProcessBuilder(ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "error", "-y",
					"-i", input, "-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", wav.toString())
					.directory(segmentDir.toFile())
					.inheritIO()
					.start();
			try {
				if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
					throw new IOException("FFmpeg timed out while extracting audio");
				}
			} finally {
				process.destroyForcibly();
			}
			if (process.exitValue() != 0) {
				throw new IOException("FFmpeg exited with code " + process.exitValue() + " while extracting audio");
			}
			return Files.readAllBytes(wav);
		} finally {
			Files.deleteIfExists(wav);
		}
	}
}
