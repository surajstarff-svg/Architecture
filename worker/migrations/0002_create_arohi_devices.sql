CREATE TABLE IF NOT EXISTS arohi_devices (
  id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  token_hash TEXT NOT NULL UNIQUE,
  device_name TEXT NOT NULL DEFAULT 'Arohi device',
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  revoked_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_arohi_devices_owner
  ON arohi_devices (owner_id, revoked_at);

CREATE TABLE IF NOT EXISTS arohi_pairing_state (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  consumed_at TEXT
);

INSERT OR IGNORE INTO arohi_pairing_state (id, consumed_at) VALUES (1, NULL);
