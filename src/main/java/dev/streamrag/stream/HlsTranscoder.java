package dev.streamrag.stream;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import dev.streamrag.config.StreamProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Runs FFmpeg, which turns a file into a simulated live HLS stream. */
@Component
class HlsTranscoder {

	private static final Logger log = LoggerFactory.getLogger(HlsTranscoder.class);
	private static final int SEGMENT_SECONDS = 6;

	private final String ffmpeg;
	private final Set<Process> running = ConcurrentHashMap.newKeySet();

	HlsTranscoder(StreamProperties properties) {
		this.ffmpeg = properties.ffmpeg();
	}

	/** Starts FFmpeg and returns immediately. */
	Process start(Path input, Path outputDir) throws IOException {
		Process process = new ProcessBuilder(command(input))
				.directory(outputDir.toFile())
				.redirectErrorStream(true)
				.start();
		running.add(process);
		process.onExit().thenRun(() -> running.remove(process));
		Thread.ofPlatform().name("ffmpeg-" + process.pid()).daemon().start(() -> logOutput(process));
		return process;
	}

	private List<String> command(Path input) {
		return List.of(ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "warning",
				"-re", "-i", input.toString(),
				"-map", "0:v:0", "-map", "0:a:0",
				"-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "-r", "30",
				// segments can only be cut at keyframes, so force one at every boundary
				"-force_key_frames", "expr:gte(t,n_forced*" + SEGMENT_SECONDS + ")",
				"-c:a", "aac", "-b:a", "128k",
				"-f", "hls",
				"-hls_time", String.valueOf(SEGMENT_SECONDS),
				"-hls_playlist_type", "event",
				"-hls_flags", "temp_file",
				"-hls_segment_filename", HlsFiles.SEGMENT_TEMPLATE,
				HlsFiles.PLAYLIST);
	}

	/** An undrained pipe fills up and blocks FFmpeg. */
	private static void logOutput(Process process) {
		try (BufferedReader output = process.inputReader()) {
			output.lines().forEach(line -> log.warn("ffmpeg[{}] {}", process.pid(), line));
		} catch (IOException | UncheckedIOException e) {
			log.debug("ffmpeg[{}] output closed", process.pid(), e);
		}
	}

	@PreDestroy
	void stopAll() throws InterruptedException {
		List<Process> processes = List.copyOf(running);
		processes.forEach(Process::destroy);
		for (Process process : processes) {
			if (!process.waitFor(3, TimeUnit.SECONDS)) {
				process.destroyForcibly();
			}
		}
	}
}
