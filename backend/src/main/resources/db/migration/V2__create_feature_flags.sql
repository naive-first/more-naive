CREATE TABLE feature_flags (
    flag_key              VARCHAR(100) PRIMARY KEY,
    description           TEXT             NOT NULL DEFAULT '',
    rollout_percentage    INTEGER          NOT NULL CHECK (rollout_percentage BETWEEN 0 AND 100),
    status                VARCHAR(32)      NOT NULL DEFAULT 'ACTIVE',
    auto_rollback_enabled BOOLEAN          NOT NULL DEFAULT TRUE,
    error_rate_threshold  DOUBLE PRECISION NOT NULL DEFAULT 0.20 CHECK (error_rate_threshold > 0.0 AND error_rate_threshold <= 1.0),
    min_sample_size       INTEGER          NOT NULL DEFAULT 20 CHECK (min_sample_size >= 1),
    window_seconds        INTEGER          NOT NULL DEFAULT 10 CHECK (window_seconds BETWEEN 5 AND 300),
    last_rollback_reason  TEXT,
    last_rollback_at      TIMESTAMPTZ,
    metrics_reset_at      TIMESTAMPTZ      NOT NULL DEFAULT NOW(),
    version               BIGINT           NOT NULL DEFAULT 1,
    created_at            TIMESTAMPTZ      NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ      NOT NULL DEFAULT NOW()
);
