ALTER TABLE comments
    ADD COLUMN ai_analysis_status VARCHAR(20) NOT NULL DEFAULT 'pending',
    ADD COLUMN ai_flagged BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ai_confidence DOUBLE PRECISION,
    ADD COLUMN ai_reason VARCHAR(1000),
    ADD COLUMN ai_model_version VARCHAR(100),
    ADD COLUMN ai_analyzed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN ai_review_status VARCHAR(20),
    ADD COLUMN ai_reviewed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN ai_reviewed_by VARCHAR(255);

UPDATE comments
SET ai_analysis_status = 'completed'
WHERE ai_analysis_status = 'pending';

CREATE INDEX idx_comments_ai_analysis ON comments(ai_analysis_status, created_at);
CREATE INDEX idx_comments_ai_review ON comments(ai_flagged, ai_review_status, ai_analyzed_at);
