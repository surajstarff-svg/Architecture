CREATE TABLE IF NOT EXISTS arohi_employees (
  employee_id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  display_name TEXT NOT NULL,
  department TEXT NOT NULL DEFAULT 'general',
  app_package TEXT,
  status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','paused')),
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);
CREATE INDEX IF NOT EXISTS idx_arohi_employees_owner ON arohi_employees(owner_id, status, created_at);

CREATE TABLE IF NOT EXISTS arohi_tasks (
  task_id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  employee_id TEXT,
  title TEXT NOT NULL,
  details TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'queued' CHECK (status IN ('queued','in_progress','waiting_approval','completed','cancelled')),
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);
CREATE INDEX IF NOT EXISTS idx_arohi_tasks_owner ON arohi_tasks(owner_id, status, created_at);

CREATE TABLE IF NOT EXISTS arohi_action_approvals (
  action_id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  employee_id TEXT,
  task_id TEXT,
  app_package TEXT NOT NULL,
  action_type TEXT NOT NULL,
  action_summary TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','approved','rejected','expired')),
  requested_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
  decided_at TEXT,
  decided_by TEXT
);
CREATE INDEX IF NOT EXISTS idx_arohi_approvals_owner ON arohi_action_approvals(owner_id, status, requested_at);

CREATE TABLE IF NOT EXISTS arohi_audit_log (
  audit_id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  actor_id TEXT NOT NULL,
  event_type TEXT NOT NULL,
  detail TEXT NOT NULL DEFAULT '',
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);
CREATE INDEX IF NOT EXISTS idx_arohi_audit_owner ON arohi_audit_log(owner_id, created_at);
