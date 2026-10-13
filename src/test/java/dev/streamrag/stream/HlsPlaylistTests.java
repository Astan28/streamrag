package dev.streamrag.stream;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HlsPlaylistTests {

	@Test
	void sumsDurationsInsteadOfMultiplyingTheIndex() {
		var playlist = HlsPlaylist.parse("""
				#EXTM3U
				#EXT-X-VERSION:3
				#EXT-X-TARGETDURATION:7
				#EXT-X-MEDIA-SEQUENCE:0
				#EXT-X-PLAYLIST-TYPE:EVENT
				#EXTINF:6.000000,
				segment_00000.ts
				#EXTINF:6.500000,
				segment_00001.ts
				#EXTINF:2.100000,
				segment_00002.ts
				#EXT-X-ENDLIST
				""");

		assertThat(playlist.ended()).isTrue();
		assertThat(playlist.segments()).containsExactly(
				new HlsSegment("segment_00000.ts", 0, 6000),
				new HlsSegment("segment_00001.ts", 6000, 12500),
				new HlsSegment("segment_00002.ts", 12500, 14600));
	}

	@Test
	void doesNotAccumulateRoundingErrors() {
		var content = "#EXTM3U\n" + "#EXTINF:6.0004,\nsegment.ts\n".repeat(1000);

		assertThat(HlsPlaylist.parse(content).segments().getLast().endMs()).isEqualTo(6_000_400);
	}

	@Test
	void isNotEndedWhileTheStreamIsRunning() {
		var playlist = HlsPlaylist.parse("#EXTM3U\r\n#EXTINF:6.0,title\r\nsegment_00000.ts\r\n");

		assertThat(playlist.ended()).isFalse();
		assertThat(playlist.segments()).containsExactly(new HlsSegment("segment_00000.ts", 0, 6000));
	}
}
