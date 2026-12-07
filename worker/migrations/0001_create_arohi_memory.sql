CREATE TABLE IF NOT EXISTS arohi_memory (
  id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  content TEXT NOT NULL,
  category TEXT NOT NULL DEFAULT 'general',
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE INDEX IF NOT EXISTS idx_arohi_memory_owner_updated
  ON arohi_memory (owner_id, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_arohi_memory_owner_category
  ON arohi_memory (owner_id, category);
