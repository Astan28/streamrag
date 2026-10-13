package dev.streamrag.stream;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** The parts of an {@code .m3u8} media playlist that we need. */
record HlsPlaylist(List<HlsSegment> segments, boolean ended) {

	private static final String DURATION_TAG = "#EXTINF:";

	static HlsPlaylist parse(String content) {
		List<HlsSegment> segments = new ArrayList<>();
		BigDecimal position = BigDecimal.ZERO;
		BigDecimal duration = null;
		boolean ended = false;
		for (String line : content.lines().map(String::strip).toList()) {
			if (line.startsWith(DURATION_TAG)) {
				duration = new BigDecimal(line.substring(DURATION_TAG.length()).split(",", 2)[0]);
			} else if (line.equals("#EXT-X-ENDLIST")) {
				ended = true;
			} else if (!line.isEmpty() && !line.startsWith("#")) {
				if (duration == null) {
					throw new IllegalArgumentException("Segment without EXTINF: " + line);
				}
				// exact sum in seconds; rounding each duration first would drift over a long stream
				BigDecimal end = position.add(duration);
				segments.add(new HlsSegment(line, toMillis(position), toMillis(end)));
				position = end;
				duration = null;
			}
		}
		return new HlsPlaylist(List.copyOf(segments), ended);
	}

	private static long toMillis(BigDecimal seconds) {
		return seconds.movePointRight(3).setScale(0, RoundingMode.HALF_UP).longValueExact();
	}
}
