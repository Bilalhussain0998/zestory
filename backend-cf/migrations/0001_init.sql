-- Zestory Cloudflare D1 SQLite Migration 0001
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS users (
  id TEXT PRIMARY KEY,
  email TEXT UNIQUE,
  display_name TEXT NOT NULL,
  preferred_name TEXT NOT NULL,
  email_verified INTEGER NOT NULL DEFAULT 0,
  deleted_at INTEGER,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS auth_identities (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  provider_type TEXT NOT NULL,
  provider_sub TEXT NOT NULL,
  password_hash TEXT,
  created_at INTEGER NOT NULL,
  UNIQUE(provider_type, provider_sub)
);

CREATE TABLE IF NOT EXISTS account_sessions (
  session_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  device_id TEXT NOT NULL,
  device_name TEXT NOT NULL,
  auth_method TEXT NOT NULL,
  email TEXT,
  refresh_token_hash TEXT NOT NULL,
  token_family_id TEXT NOT NULL,
  is_revoked INTEGER NOT NULL DEFAULT 0,
  expires_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  last_active_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_sessions_user ON account_sessions(user_id, is_revoked);

CREATE TABLE IF NOT EXISTS verification_tokens (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  purpose TEXT NOT NULL,
  token_hash TEXT NOT NULL,
  expires_at INTEGER NOT NULL,
  consumed_at INTEGER,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS households (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  description TEXT NOT NULL DEFAULT '',
  owner_user_id TEXT NOT NULL REFERENCES users(id),
  default_servings INTEGER NOT NULL DEFAULT 4,
  deleted_at INTEGER,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS household_members (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL REFERENCES households(id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  display_name TEXT NOT NULL,
  role TEXT NOT NULL,
  membership_status TEXT NOT NULL DEFAULT 'ACTIVE',
  granted_permissions_json TEXT NOT NULL DEFAULT '[]',
  revoked_permissions_json TEXT NOT NULL DEFAULT '[]',
  joined_at INTEGER NOT NULL,
  UNIQUE(household_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_hh_members_user ON household_members(user_id, membership_status);

CREATE TABLE IF NOT EXISTS household_invitations (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL REFERENCES households(id) ON DELETE CASCADE,
  invited_by_user_id TEXT NOT NULL REFERENCES users(id),
  target_email TEXT,
  invite_code TEXT NOT NULL UNIQUE,
  assigned_role TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'PENDING',
  accepted_by_user_id TEXT,
  expires_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS household_activities (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL REFERENCES households(id) ON DELETE CASCADE,
  actor_user_id TEXT NOT NULL,
  actor_name TEXT NOT NULL,
  category TEXT NOT NULL,
  title TEXT NOT NULL,
  summary TEXT NOT NULL,
  target_resource_id TEXT,
  target_resource_type TEXT,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_hh_activities_hh ON household_activities(household_id, created_at DESC);

CREATE TABLE IF NOT EXISTS sync_change_log (
  server_seq INTEGER PRIMARY KEY AUTOINCREMENT,
  operation_id TEXT NOT NULL UNIQUE,
  user_id TEXT NOT NULL,
  household_id TEXT,
  domain TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  operation_type TEXT NOT NULL,
  entity_version INTEGER NOT NULL,
  device_id TEXT NOT NULL,
  payload_digest TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  idempotency_key TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_sync_log_scope ON sync_change_log(domain, household_id, user_id, server_seq);

CREATE TABLE IF NOT EXISTS deletion_tombstones (
  tombstone_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  household_id TEXT,
  domain TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  deleted_by_user TEXT NOT NULL,
  deleted_at INTEGER NOT NULL,
  retention_until INTEGER NOT NULL,
  can_restore INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_tombstones_scope ON deletion_tombstones(domain, household_id, user_id);

CREATE TABLE IF NOT EXISTS sync_conflicts (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  household_id TEXT,
  domain TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  entity_title TEXT NOT NULL,
  local_version INTEGER NOT NULL,
  remote_version INTEGER NOT NULL,
  local_modified_at INTEGER NOT NULL,
  remote_modified_at INTEGER NOT NULL,
  source_summary TEXT NOT NULL,
  local_summary TEXT NOT NULL,
  remote_summary TEXT NOT NULL,
  is_resolved INTEGER NOT NULL DEFAULT 0,
  applied_policy TEXT,
  resolved_at INTEGER,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS cloud_backups (
  backup_id TEXT PRIMARY KEY,
  owner_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  file_name TEXT NOT NULL,
  object_key TEXT NOT NULL UNIQUE,
  schema_version INTEGER NOT NULL,
  checksum_sha256 TEXT NOT NULL,
  is_encrypted INTEGER NOT NULL DEFAULT 1,
  record_counts_json TEXT NOT NULL DEFAULT '{}',
  size_bytes INTEGER NOT NULL DEFAULT 0,
  is_verified INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_backups_owner ON cloud_backups(owner_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS media_assets (
  id TEXT PRIMARY KEY,
  owner_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  household_id TEXT,
  object_key TEXT NOT NULL UNIQUE,
  mime_type TEXT NOT NULL,
  size_bytes INTEGER NOT NULL,
  checksum_sha256 TEXT NOT NULL,
  deleted_at INTEGER,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS ai_usage_logs (
  id TEXT PRIMARY KEY,
  user_id TEXT,
  request_id TEXT NOT NULL,
  trace_id TEXT NOT NULL,
  capability TEXT NOT NULL,
  provider_id TEXT NOT NULL,
  model_identifier TEXT NOT NULL,
  latency_ms INTEGER NOT NULL,
  prompt_tokens INTEGER,
  completion_tokens INTEGER,
  cache_hit INTEGER NOT NULL DEFAULT 0,
  success INTEGER NOT NULL,
  error_code TEXT,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS audit_logs (
  id TEXT PRIMARY KEY,
  user_id TEXT,
  action TEXT NOT NULL,
  severity TEXT NOT NULL,
  resource_type TEXT NOT NULL,
  outcome TEXT NOT NULL,
  detail TEXT NOT NULL,
  correlation_id TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS blob_objects (
  object_key TEXT PRIMARY KEY,
  content_type TEXT NOT NULL,
  data_base64 TEXT NOT NULL,
  size_bytes INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);
