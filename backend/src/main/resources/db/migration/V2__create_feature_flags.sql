CREATE TABLE feature_flags (
    flag_key           VARCHAR(100) PRIMARY KEY,
    rollout_percentage INTEGER      NOT NULL CHECK (rollout_percentage BETWEEN 0 AND 100),
    version            BIGINT       NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL
);
