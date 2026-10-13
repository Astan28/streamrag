UPDATE streams SET status = 'FAILED' WHERE status = 'PROCESSING';

-- at most one row can have this status, even when two requests race
CREATE UNIQUE INDEX streams_one_active_idx ON streams (status) WHERE status = 'PROCESSING';
