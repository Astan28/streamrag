package dev.streamrag.stream;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/streams")
class StreamController {

	record StartRequest(String fileName) {
	}

	record StartResponse(UUID streamId, String playlistUrl) {
	}

	private final StreamService streams;

	StreamController(StreamService streams) {
		this.streams = streams;
	}

	/** The playlist appears only after the first segment is complete, several seconds after this returns. */
	@PostMapping
	StartResponse start(@RequestBody StartRequest request) {
		UUID id = streams.start(request.fileName());
		return new StartResponse(id, "/hls/" + id + "/" + HlsFiles.PLAYLIST);
	}

	@GetMapping("/{id}")
	StreamInfo get(@PathVariable UUID id) {
		return streams.get(id);
	}
}
