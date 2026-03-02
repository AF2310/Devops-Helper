-- SQL schema for credential storage (future migration from JSON file)
-- Use this to store credentials securely in a database instead of a flat file

CREATE TABLE IF NOT EXISTS users (
    id          SERIAL PRIMARY KEY,
    username    VARCHAR(100) UNIQUE NOT NULL,
    password_hash VARCHAR(64) NOT NULL,  -- SHA-256 hex digest
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Index for fast username lookups during login
CREATE INDEX idx_users_username ON users(username);

-- Insert default admin user (SHA-256 of '1234')
-- In production, use bcrypt or argon2 instead of SHA-256
INSERT INTO users (username, password_hash)
VALUES ('admin', '03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4')
ON CONFLICT (username) DO NOTHING;

-- Upload audit log for tracking file uploads
CREATE TABLE IF NOT EXISTS upload_log (
    id          SERIAL PRIMARY KEY,
    filename    VARCHAR(255) NOT NULL,
    file_size   BIGINT NOT NULL,
    uploaded_by VARCHAR(100),
    uploaded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    ip_address  VARCHAR(45)
);
