# StreamRAG

StreamRAG transcribes and indexes an HLS video stream while it is playing, so you can ask questions about what has been
said so far. Every answer links to its source as `[mm:ss]`, and a click on the link moves the player to that moment.

![Demo: a question about the talk is answered with a citation, a click on it moves the player to 01:55, and a question the talk has not answered is refused](docs/demo.gif)

*Unedited speed. Video: excerpt from a talk by Leo Antunes, DENOG17,
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), [source and changes](#evaluation-recording).*

**Measured on a 28-minute talk:** the right passage is in the top 5 for 92% of questions, 20 of 24 answers were correct, and
5 of 6 unanswerable questions were refused. [Details and limits](#results)

**Stack:** Java 21, Spring Boot, Spring AI, PostgreSQL + pgvector, whisper.cpp, Ollama (BGE-M3, Qwen3), FFmpeg, hls.js,
Docker Compose, Testcontainers

## How it works

```mermaid
flowchart LR
    file[media/*.mp4] -->|FFmpeg, real time| hls[HLS playlist + 6 s segments]
    hls -->|Spring Boot| player[hls.js player]
    hls --> watcher[HlsWatcher]
    watcher -->|30 s audio windows| whisper[whisper.cpp]
    whisper -->|45 s chunks| bge[BGE-M3 via Ollama]
    bge --> db[(PostgreSQL + pgvector)]

    question[Question] --> vector[Vector search]
    question --> text[Full-text search]
    db --- vector
    db --- text
    vector --> rrf[RRF, top 5]
    text --> rrf
    rrf --> llm[LLM via Ollama]
    llm --> answer[Answer + citations]
    answer -.->|seek| player
```

The live stream is simulated: FFmpeg reads a file at playback speed and writes an `event` playlist. Everything after
that sees only the playlist, as it would with a real source.

## Quick start

Tested on Windows 11 with Docker Desktop and an RTX 5060 (8 GB).

You need:

- Docker with Compose and an NVIDIA GPU available to containers
- [Ollama](https://ollama.com) running on the host
- about 15 GB of free disk space for images and models

```bash
ollama pull bge-m3
ollama pull qwen3:8b

cp .env.example .env          # then set your own POSTGRES_PASSWORD
cp /path/to/lecture.mp4 media/

docker compose up -d --build --wait
```

The first start downloads the Whisper image and model, which takes a while. Then open <http://localhost:8080>, type
`lecture.mp4` and start the stream. The question box unlocks when the first part is indexed. That takes about a minute
of speech.

Only `.mp4` files with both a video and an audio track are supported. One stream can run at a time.

### Development

Running the application or the evaluation outside Docker needs JDK 21 and FFmpeg on the `PATH`. Tests need only JDK 21
and Docker; Whisper, the embeddings and the LLM are replaced by fakes.

```bash
./mvnw test                                    # on Windows: .\mvnw.cmd test
docker compose up -d --wait postgres whisper   # dependencies only
./mvnw spring-boot:run                         # stop the "app" container first, both use port 8080
```

## API

| Request | Response |
|---|---|
| `POST /api/streams` `{"fileName": "lecture.mp4"}` | `{"streamId", "playlistUrl"}`, or 409 when a stream is already running |
| `GET /api/streams/{id}` | `{"status", "indexedUntilMs"}` |
| `GET /hls/{id}/index.m3u8` | HLS playlist; segments are next to it |
| `POST /api/streams/{id}/ask` `{"question": "..."}` | `{"answerable", "answer", "citations": [{"startMs", "endMs", "text"}]}` |

Errors use the `application/problem+json` format.

## Technical decisions

The full list with alternatives is in [docs/DECISIONS.md](docs/DECISIONS.md). The most important ones:

- **Hybrid search in plain SQL.** Vector search finds meaning, full-text search finds names and exact terms. Reciprocal
  Rank Fusion merges the two by position, because their scores are not comparable.
- **The LLM never writes timestamps.** It returns fragment numbers, and the backend maps them to times and drops
  numbers that do not exist. An answer without a valid citation is shown as "no answer".
- **Overlapping audio windows.** Whisper gets 30 s windows with a 6 s overlap, so words at a border are not cut. The
  next window continues after the last stored words, which it finds by comparing text, because Whisper splits and times
  the same speech differently in each window.
- **Voice activity detection.** Without it Whisper returned "Thank you." for 30 s of silence, and that would have become
  searchable.
- **The playlist is the queue.** One thread polls it and does all the processing. If transcription is slow, segments
  wait on disk, in order.
- **Embeddings on the CPU.** On an 8 GB GPU, Ollama kept swapping the embedding model and the LLM. Moving the smaller one
  to the CPU cut embedding plus answer from about 10 s to 4 s in a direct test.

## Results

Measured on one 28-minute English talk ([credits](#evaluation-recording)), streamed live through the whole
pipeline. Full output: [eval/results.md](eval/results.md), questions: [eval/questions.json](eval/questions.json).

| Search | Recall@5 | MRR |
|---|---|---|
| Vector | 0.917 | 0.776 |
| Full-text | **0.958** | 0.785 |
| Hybrid (used by the app) | 0.917 | **0.806** |

| Measure | Result |
|---|---|
| Unanswerable questions refused | 5 of 6 |
| Answerable questions answered | 23 of 24 |
| Answers that were correct | 20 of 24, plus 1 incomplete |
| Speech to searchable text | median 38.8 s, p95 61.6 s |

**Hybrid search is not a clear winner.** It ranks the right chunk slightly higher, but finds it for one question fewer than
full-text search. With 24 questions one question is worth 0.042, so these differences are too small to prove anything.

- *Why hybrid loses questions:* RRF rewards chunks that both searches place fairly well. For question 11 (peak traffic) the
  right chunk was second in full-text search but outside the vector top 5, for question 2 (the speaker's role) fourth in
  vector search but outside the full-text top 5. Both fell out of the merged top 5.
- *Wrong answers:* for question 2 the model made up a role from unrelated chunks instead of refusing. For question 19 it named
  the CDN itself instead of the caching hierarchy; the retrieval hit there was a chunk that only touches the expected interval,
  which the metric counts. Question 21 got "HTTP requests" without the query string or header.
- *Missed refusal:* asked which cloud provider is used, the model answered "the hyperscaler of choice". It invented nothing, but
  it should have refused.

**How it was checked.** Questions 1-24 were checked against the recording. For questions 25-30 the information was searched for in
two transcripts, and the passages where it could appear were listened to. Correctness of the answers was judged by reading them, in
a second run with the same model and data; it is not part of the automatic report.

**What the test does not cover.** One speaker, one language, clear audio, and questions written by someone who knew the transcript.
Each search passes 20 candidates to RRF, and the talk has only 45 chunks, so retrieval is easier than on a long stream.

To repeat it after a completed stream of the evaluated file:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=eval   # writes eval/results.md
```

### Evaluation recording

"Edge-of-Your-Seat Streaming: inside waipu's terabit-scale live-video CDN" by Leo Antunes, DENOG17,
[media.ccc.de](https://media.ccc.de/v/denog17-75852-edge-of-your-seat-streaming-inside-waipu-s-terrabit-scale-live-video-cdn),
licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The recording is not part of this repository,
except for a short silent excerpt in the demo GIF, cropped and scaled down. Changes:
the app re-encodes it to HLS and transcribes it automatically. The speaker and the organisers have no connection to this project.

## Limitations

- **Delay.** Text becomes searchable only when its chunk is full. A 30 s window and a 45 s chunk alone add tens of
  seconds. Smaller ones would be faster, but Whisper would get less context and answers would be split more often.
- **No Polish stemming.** PostgreSQL has no Polish text search configuration, so full-text search uses `simple` and matches
  only identical word forms: "profesor" does not find "profesorach". Vector search partly makes up for it.
- **Transcription errors** go straight into the index. Overlapping speech and quiet voices are the weakest points.
- **Citations are chunks** of up to 60 s, so a link leads to the start of a passage, not to the exact sentence. The system
  checks that a cited fragment exists, not that it supports the answer.
- **Restarts.** A stream interrupted by a restart is marked as failed and is not resumed.
- **No authentication.** Ports are published on localhost only.

## Possible next steps

- A reranker model after RRF
- Polish lemmatisation for full-text search
- Lower-latency transport with Media over QUIC (MoQ)

## License

The code is available under the [MIT License](LICENSE). The talk excerpt in the demo GIF stays under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), and the bundled hls.js under
[its own license](src/main/resources/static/vendor/hls-LICENSE.txt).
