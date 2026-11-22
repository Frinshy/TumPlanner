-- Mapping version of the connector code that last synced this row. When the server ships a newer version,
-- it re-runs the connector on startup instead of waiting for the next interval.
ALTER TABLE app.connector ADD COLUMN version int NOT NULL DEFAULT 0;
