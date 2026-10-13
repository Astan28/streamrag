package dev.streamrag.transcription;

import java.util.List;

/** Speech to text; times are relative to the start of the audio. */
interface Transcriber {

	List<TranscriptFragment> transcribe(byte[] wav);
}
