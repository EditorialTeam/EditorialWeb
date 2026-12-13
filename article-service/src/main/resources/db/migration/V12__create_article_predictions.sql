CREATE TABLE article_predictions (
    article_id BIGINT PRIMARY KEY REFERENCES articles(id) ON DELETE CASCADE,
    approval_probability DOUBLE PRECISION NOT NULL CHECK (approval_probability >= 0.0 AND approval_probability <= 1.0),
    recommended_approved BOOLEAN NOT NULL,
    predicted_engagement_level VARCHAR(16) NOT NULL CHECK (predicted_engagement_level IN ('LOW', 'MEDIUM', 'HIGH')),
    prob_low DOUBLE PRECISION NOT NULL CHECK (prob_low >= 0.0 AND prob_low <= 1.0),
    prob_medium DOUBLE PRECISION NOT NULL CHECK (prob_medium >= 0.0 AND prob_medium <= 1.0),
    prob_high DOUBLE PRECISION NOT NULL CHECK (prob_high >= 0.0 AND prob_high <= 1.0),
    input_fingerprint VARCHAR(64) NOT NULL,
    model_name VARCHAR(100) NOT NULL,
    model_version VARCHAR(100) NOT NULL,
    calculated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_article_predictions_calculated_at
    ON article_predictions(calculated_at);
