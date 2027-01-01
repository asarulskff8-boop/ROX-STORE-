-- Sweet App (Store 3D) Cloudflare D1 Database Schema

CREATE TABLE IF NOT EXISTS users (
  uid TEXT PRIMARY KEY,
  email TEXT NOT NULL UNIQUE,
  display_name TEXT NOT NULL,
  photo_url TEXT,
  email_verified INTEGER NOT NULL DEFAULT 0,
  is_blocked INTEGER NOT NULL DEFAULT 0,
  fcm_token TEXT,
  created_at INTEGER NOT NULL,
  last_login_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS developers (
  user_id TEXT PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
  mobile_number TEXT NOT NULL,
  full_name TEXT NOT NULL,
  date_of_birth TEXT NOT NULL,
  address TEXT NOT NULL,
  privacy_accepted INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS categories (
  id TEXT PRIMARY KEY,
  name_en TEXT NOT NULL,
  name_bn TEXT NOT NULL,
  is_game INTEGER NOT NULL DEFAULT 0,
  icon_key TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS banners (
  id TEXT PRIMARY KEY,
  title_en TEXT NOT NULL,
  title_bn TEXT NOT NULL,
  subtitle_en TEXT NOT NULL,
  subtitle_bn TEXT NOT NULL,
  badge_en TEXT NOT NULL,
  badge_bn TEXT NOT NULL,
  drawable_key TEXT NOT NULL,
  target_app_id TEXT,
  active INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS apps (
  id TEXT PRIMARY KEY,
  package_name TEXT NOT NULL UNIQUE,
  name TEXT NOT NULL,
  short_desc TEXT NOT NULL,
  full_desc TEXT NOT NULL,
  whats_new TEXT NOT NULL,
  developer_id TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  developer_name TEXT NOT NULL,
  is_game INTEGER NOT NULL DEFAULT 0,
  category_id TEXT NOT NULL,
  version_name TEXT NOT NULL,
  version_code INTEGER NOT NULL,
  size_bytes INTEGER NOT NULL,
  min_sdk INTEGER NOT NULL DEFAULT 26,
  sha256 TEXT NOT NULL,
  signature_hash TEXT NOT NULL,
  permissions_json TEXT NOT NULL,
  icon_r2_key TEXT NOT NULL,
  screenshots_json TEXT NOT NULL,
  video_r2_key TEXT,
  apk_r2_key TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'PENDING', -- PENDING | PUBLISHED | REJECTED | REMOVED
  rejection_reason TEXT,
  scan_result TEXT NOT NULL DEFAULT 'CLEAN',
  scan_details TEXT NOT NULL,
  is_featured INTEGER NOT NULL DEFAULT 0,
  rating_avg REAL NOT NULL DEFAULT 0,
  rating_count INTEGER NOT NULL DEFAULT 0,
  downloads_count INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS upload_sessions (
  upload_id TEXT PRIMARY KEY,
  r2_upload_id TEXT NOT NULL,
  r2_key TEXT NOT NULL,
  user_id TEXT NOT NULL,
  package_name TEXT NOT NULL,
  version_code INTEGER NOT NULL,
  total_bytes INTEGER NOT NULL,
  expected_sha256 TEXT NOT NULL,
  signature_hash TEXT NOT NULL,
  parts_json TEXT NOT NULL DEFAULT '[]',
  category TEXT NOT NULL DEFAULT 'APK',
  content_type TEXT NOT NULL DEFAULT 'application/vnd.android.package-archive',
  file_name TEXT NOT NULL DEFAULT 'package.apk',
  app_id TEXT,
  expires_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS downloads (
  user_id TEXT NOT NULL,
  app_id TEXT NOT NULL,
  version_code INTEGER NOT NULL,
  downloaded_at INTEGER NOT NULL,
  PRIMARY KEY (user_id, app_id)
);

CREATE TABLE IF NOT EXISTS reviews (
  id TEXT PRIMARY KEY,
  app_id TEXT NOT NULL REFERENCES apps(id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  user_name TEXT NOT NULL,
  rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
  comment TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS reports (
  id TEXT PRIMARY KEY,
  app_id TEXT NOT NULL REFERENCES apps(id) ON DELETE CASCADE,
  reporter_id TEXT NOT NULL,
  reason TEXT NOT NULL,
  details TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS rate_limits (
  bucket_key TEXT PRIMARY KEY,
  window_start INTEGER NOT NULL,
  hit_count INTEGER NOT NULL
);

-- Encrypted server-side Cloudflare R2 S3 API configuration (admin-only, AES-256-GCM)
CREATE TABLE IF NOT EXISTS r2_storage_configs (
  id TEXT PRIMARY KEY,
  account_id TEXT NOT NULL,
  bucket_name TEXT NOT NULL,
  endpoint_url TEXT NOT NULL,
  public_domain TEXT,
  access_key_encrypted TEXT NOT NULL,
  secret_key_encrypted TEXT NOT NULL,
  access_key_masked TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'DISCONNECTED', -- CONNECTED | DISCONNECTED | CONFIGURATION_ERROR
  last_error TEXT,
  last_tested_at INTEGER,
  updated_at INTEGER NOT NULL,
  updated_by_uid TEXT NOT NULL
);

-- Indexed Cloudflare R2 uploaded file catalog for storage telemetry & file management
CREATE TABLE IF NOT EXISTS r2_files (
  r2_key TEXT PRIMARY KEY,
  file_name TEXT NOT NULL,
  category TEXT NOT NULL, -- APK | ZIP | ICON | SCREENSHOT | IMAGE | OTHER
  content_type TEXT NOT NULL,
  size_bytes INTEGER NOT NULL,
  app_id TEXT,
  uploaded_by_uid TEXT NOT NULL,
  public_url TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_r2_files_created_at ON r2_files(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_r2_files_category ON r2_files(category);
