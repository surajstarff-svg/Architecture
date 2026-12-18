PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS players (
  id TEXT PRIMARY KEY,
  nickname TEXT NOT NULL CHECK(length(nickname) BETWEEN 2 AND 40),
  ff_uid TEXT NOT NULL UNIQUE CHECK(length(ff_uid) BETWEEN 5 AND 20),
  token_hash TEXT NOT NULL UNIQUE,
  points INTEGER NOT NULL DEFAULT 0 CHECK(points >= 0),
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
  disabled INTEGER NOT NULL DEFAULT 0 CHECK(disabled IN (0,1))
);
CREATE TABLE IF NOT EXISTS matches (
  id TEXT PRIMARY KEY,
  title TEXT NOT NULL CHECK(length(title) BETWEEN 3 AND 80),
  mode TEXT NOT NULL CHECK(mode IN ('Solo','Duo','Squad')),
  starts_at TEXT NOT NULL,
  slots INTEGER NOT NULL CHECK(slots BETWEEN 2 AND 100),
  status TEXT NOT NULL DEFAULT 'open' CHECK(status IN ('open','full','live','completed','cancelled')),
  room_id TEXT,
  room_password TEXT,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE TABLE IF NOT EXISTS match_entries (
  match_id TEXT NOT NULL REFERENCES matches(id),
  player_id TEXT NOT NULL REFERENCES players(id),
  joined_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
  PRIMARY KEY(match_id, player_id)
);
CREATE TABLE IF NOT EXISTS point_events (
  id TEXT PRIMARY KEY,
  player_id TEXT NOT NULL REFERENCES players(id),
  delta INTEGER NOT NULL CHECK(delta BETWEEN -10000 AND 10000),
  reason TEXT NOT NULL CHECK(length(reason) BETWEEN 3 AND 160),
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE TABLE IF NOT EXISTS claim_requests (
  id TEXT PRIMARY KEY,
  player_id TEXT NOT NULL REFERENCES players(id),
  note TEXT NOT NULL CHECK(length(note) BETWEEN 5 AND 500),
  status TEXT NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','reviewed','closed')),
  admin_note TEXT,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX IF NOT EXISTS idx_matches_status_time ON matches(status, starts_at);
CREATE INDEX IF NOT EXISTS idx_points_player_time ON point_events(player_id, created_at);
CREATE INDEX IF NOT EXISTS idx_claim_status_time ON claim_requests(status, created_at);