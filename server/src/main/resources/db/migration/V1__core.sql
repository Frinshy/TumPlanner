-- Everything lives in schema "app". Supabase exposes "public" through its Data API (PostgREST);
-- "app" is not exposed, and RLS without policies is a second lock. Only Ktor connects to the database.
CREATE SCHEMA IF NOT EXISTS app;

-- One row per Supabase user. "seq" is the user's last change sequence; locking this row serializes
-- all writes of one user, so records become visible to pulls in strict seq order.
CREATE TABLE app.app_user (
    id         uuid PRIMARY KEY,
    email      text NOT NULL,
    seq        bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- All synced data. "source" is connector-owned, "user_state" is the user-owned CRDT (RecordState JSON).
CREATE TABLE app.record (
    user_id    uuid NOT NULL REFERENCES app.app_user (id) ON DELETE CASCADE,
    collection text NOT NULL,
    id         text NOT NULL,
    source     jsonb,
    user_state jsonb NOT NULL DEFAULT '{}'::jsonb,
    seq        bigint NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, collection, id)
);
CREATE INDEX record_user_seq ON app.record (user_id, seq);

-- Mutation ids already applied: makes pushes idempotent.
CREATE TABLE app.applied_mutation (
    user_id    uuid NOT NULL REFERENCES app.app_user (id) ON DELETE CASCADE,
    id         text NOT NULL,
    applied_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, id)
);

-- Connector credentials (AES-GCM, key only in the VPS environment) and scheduling state.
CREATE TABLE app.connector (
    user_id      uuid NOT NULL REFERENCES app.app_user (id) ON DELETE CASCADE,
    source       text NOT NULL,
    secret       bytea NOT NULL,
    state        text NOT NULL DEFAULT 'OK',
    failures     int NOT NULL DEFAULT 0,
    next_run_at  timestamptz NOT NULL DEFAULT now(),
    last_success timestamptz,
    last_error   text,
    PRIMARY KEY (user_id, source)
);

ALTER TABLE app.app_user ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.record ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.applied_mutation ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.connector ENABLE ROW LEVEL SECURITY;
