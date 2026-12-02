CREATE TABLE IF NOT EXISTS alarms (
  id TEXT PRIMARY KEY,
  date TEXT NOT NULL,
  hour INTEGER NOT NULL,
  minute INTEGER NOT NULL,
  label TEXT NOT NULL DEFAULT '',
  enabled INTEGER NOT NULL DEFAULT 1,
  snooze_minutes INTEGER NOT NULL DEFAULT 5,
  source TEXT NOT NULL DEFAULT 'USER',
  updated_at_millis INTEGER NOT NULL,
  deleted INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_alarms_date ON alarms(date, hour, minute);

CREATE TABLE IF NOT EXISTS agent_logs (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  timestamp_millis INTEGER NOT NULL,
  tool_name TEXT NOT NULL,
  summary TEXT NOT NULL,
  success INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS oauth_clients (
  client_id TEXT PRIMARY KEY,
  client_name TEXT NOT NULL,
  redirect_uris TEXT NOT NULL,
  created_at_millis INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS oauth_pending (
  state TEXT PRIMARY KEY,
  client_id TEXT NOT NULL,
  redirect_uri TEXT NOT NULL,
  code_challenge TEXT NOT NULL,
  code_challenge_method TEXT NOT NULL,
  client_state TEXT,
  scope TEXT,
  expires_at_millis INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS oauth_codes (
  code TEXT PRIMARY KEY,
  client_id TEXT NOT NULL,
  redirect_uri TEXT NOT NULL,
  code_challenge TEXT NOT NULL,
  github_user TEXT NOT NULL,
  expires_at_millis INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS oauth_tokens (
  access_token TEXT PRIMARY KEY,
  client_id TEXT NOT NULL,
  github_user TEXT NOT NULL,
  expires_at_millis INTEGER NOT NULL
);
