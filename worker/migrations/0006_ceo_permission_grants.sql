CREATE TABLE IF NOT EXISTS arohi_permission_grants (
  grant_id TEXT PRIMARY KEY,
  permission_key TEXT NOT NULL,
  scope TEXT NOT NULL,
  limits_json TEXT NOT NULL DEFAULT '{}',
  created_by TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  expires_at TEXT,
  revoked_at TEXT,
  revoked_by TEXT
);
CREATE INDEX IF NOT EXISTS idx_arohi_permission_grants_active
  ON arohi_permission_grants(permission_key, revoked_at, expires_at);
