# StreamRAG

StreamRAG transcribes and indexes an HLS video stream while it is playing, so you can ask questions about what has been
said so far. Every answer links to its source as `[mm:ss]`, and a click on the link moves the player to that moment.

<!-- TODO: demo GIF -->
*Demo GIF: to be added.*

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

*Not measured yet. The evaluation set has to be checked against the recording by a human first; the program refuses to
run before that.*

The evaluation uses 24 questions with a known answer interval and 6 questions the recording does not answer. It compares
vector, full-text and hybrid search (Recall@5, MRR) and measures correct refusals and the delay from speech to
searchable text. To run it after a completed stream of the evaluated file:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=eval   # writes eval/results.md
```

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
