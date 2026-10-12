package dev.streamrag.stream;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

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
	private volatile boolean stopping;

	HlsTranscoder(StreamProperties properties) {
		this.ffmpeg = properties.ffmpeg();
	}

	/** Starts FFmpeg and returns immediately; {@code onExit} receives the exit code. */
	void start(Path input, Path outputDir, IntConsumer onExit) throws IOException {
		Process process = new ProcessBuilder(command(input))
				.directory(outputDir.toFile())
				.redirectErrorStream(true)
				.start();
		running.add(process);
		Thread.ofPlatform().name("ffmpeg-" + process.pid()).daemon().start(() -> supervise(process, onExit));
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

	private void supervise(Process process, IntConsumer onExit) {
		int exitCode = -1;
		try {
			// an undrained pipe fills up and blocks FFmpeg
			try (BufferedReader output = process.inputReader()) {
				output.lines().forEach(line -> log.warn("ffmpeg[{}] {}", process.pid(), line));
			}
			exitCode = process.waitFor();
		} catch (Exception e) {
			log.error("Lost control of ffmpeg[{}]", process.pid(), e);
			process.destroyForcibly();
		} finally {
			running.remove(process);
		}
		if (!stopping) {
			log.info("ffmpeg[{}] exited with code {}", process.pid(), exitCode);
			onExit.accept(exitCode);
		}
	}

	@PreDestroy
	void stopAll() throws InterruptedException {
		stopping = true;
		List<Process> processes = List.copyOf(running);
		processes.forEach(Process::destroy);
		for (Process process : processes) {
			if (!process.waitFor(3, TimeUnit.SECONDS)) {
				process.destroyForcibly();
			}
		}
	}
}
