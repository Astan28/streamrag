package dev.streamrag.stream;

/** @param startMs position in the stream, summed from the durations of all earlier segments */
public record HlsSegment(String fileName, long startMs, long endMs) {
}
