-- SQL schema for credential storage (future migration from JSON file)
-- Use this to store credentials securely in a database instead of a flat file

CREATE TABLE IF NOT EXISTS users (
    id          SERIAL PRIMARY KEY,
    username    VARCHAR(100) UNIQUE NOT NULL,
    -- PBKDF2 format: iterations:base64salt:base64hash
    password_hash TEXT NOT NULL,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Index for fast username lookups during login
CREATE INDEX idx_users_username ON users(username);

-- Upload audit log for tracking file uploads
CREATE TABLE IF NOT EXISTS upload_log (
    id          SERIAL PRIMARY KEY,
    filename    VARCHAR(255) NOT NULL,
    file_size   BIGINT NOT NULL,
    uploaded_by VARCHAR(100),
    uploaded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    ip_address  VARCHAR(45)
);
