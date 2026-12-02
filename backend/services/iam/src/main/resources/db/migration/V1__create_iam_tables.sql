CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    normalized_username VARCHAR(32) NOT NULL,
    password_hash VARCHAR(60) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_accounts_normalized_username UNIQUE (normalized_username),
    CONSTRAINT chk_accounts_username CHECK (normalized_username ~ '^[a-z0-9._-]{3,32}$'),
    CONSTRAINT chk_accounts_status CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE authentication_sessions (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_authentication_sessions_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_authentication_sessions_accounts FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE CASCADE,
    CONSTRAINT chk_authentication_sessions_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_authentication_sessions_account ON authentication_sessions (account_id);

CREATE TABLE authorization_codes (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    client_id VARCHAR(128) NOT NULL,
    redirect_uri VARCHAR(2048) NOT NULL,
    scopes VARCHAR(512) NOT NULL,
    code_challenge VARCHAR(43) NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    consumed_at TIMESTAMP WITH TIME ZONE,
    refresh_token_family_id UUID,
    CONSTRAINT uq_authorization_codes_code_hash UNIQUE (code_hash),
    CONSTRAINT fk_authorization_codes_accounts FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE CASCADE,
    CONSTRAINT chk_authorization_codes_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_authorization_codes_account ON authorization_codes (account_id);
CREATE INDEX idx_authorization_codes_refresh_family ON authorization_codes (refresh_token_family_id);

CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    client_id VARCHAR(128) NOT NULL,
    family_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    scopes VARCHAR(512) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    rotated_at TIMESTAMP WITH TIME ZONE,
    revoked_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_accounts FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE CASCADE,
    CONSTRAINT chk_refresh_tokens_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);
CREATE INDEX idx_refresh_tokens_account ON refresh_tokens (account_id);
