-- One calendar subscription per user. The token is the secret part of the feed URL; a new one replaces the old.
CREATE TABLE app.calendar_feed (
    user_id    uuid PRIMARY KEY REFERENCES app.app_user (id) ON DELETE CASCADE,
    token      text NOT NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE app.calendar_feed ENABLE ROW LEVEL SECURITY;
