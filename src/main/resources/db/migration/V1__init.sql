CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE streams (
    id         uuid        PRIMARY KEY,
    file_name  text        NOT NULL,
    status     text        NOT NULL CHECK (status IN ('PROCESSING', 'COMPLETED', 'FAILED')),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE transcript_segments (
    id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stream_id uuid   NOT NULL REFERENCES streams (id) ON DELETE CASCADE,
    start_ms  bigint NOT NULL,
    end_ms    bigint NOT NULL,
    text      text   NOT NULL,
    CHECK (start_ms >= 0 AND end_ms >= start_ms)
);

CREATE INDEX transcript_segments_stream_start_idx ON transcript_segments (stream_id, start_ms);

CREATE TABLE chunks (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stream_id   uuid         NOT NULL REFERENCES streams (id) ON DELETE CASCADE,
    chunk_index integer      NOT NULL,
    start_ms    bigint       NOT NULL,
    end_ms      bigint       NOT NULL,
    text        text         NOT NULL,
    embedding   vector(1024) NOT NULL,
    tsv         tsvector     GENERATED ALWAYS AS (to_tsvector('simple', text)) STORED,
    indexed_at  timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (stream_id, chunk_index),
    CHECK (start_ms >= 0 AND end_ms >= start_ms)
);

CREATE INDEX chunks_embedding_idx ON chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX chunks_tsv_idx ON chunks USING gin (tsv);
