ALTER TABLE arohi_tasks ADD COLUMN manager_batch_id TEXT;
CREATE INDEX IF NOT EXISTS idx_arohi_tasks_manager_batch ON arohi_tasks(manager_batch_id, owner_id, created_at);

CREATE TABLE IF NOT EXISTS arohi_manager_runs (
  batch_id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  goal TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','in_progress','completed','failed','cancelled')),
  review_text TEXT,
  execution_error TEXT,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);
CREATE INDEX IF NOT EXISTS idx_arohi_manager_runs_owner ON arohi_manager_runs(owner_id, status, created_at);
