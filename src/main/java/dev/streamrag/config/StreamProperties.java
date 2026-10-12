package dev.streamrag.config;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param mediaDir the only folder input files may come from
 * @param hlsDir   where playlists and segments are written, one folder per stream
 * @param ffmpeg   FFmpeg executable
 */
@ConfigurationProperties("streamrag.stream")
public record StreamProperties(Path mediaDir, Path hlsDir, String ffmpeg) {
}
