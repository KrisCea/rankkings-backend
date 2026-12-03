CREATE TABLE content_reports (
    id VARCHAR(255) PRIMARY KEY,
    reporter_id VARCHAR(255) NOT NULL,
    target_type VARCHAR(20) NOT NULL,
    target_id VARCHAR(255) NOT NULL,
    category VARCHAR(40) NOT NULL,
    details TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'pending',
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    reviewed_by VARCHAR(255),
    resolution_note TEXT
);

CREATE INDEX idx_content_reports_status_submitted
    ON content_reports(status, submitted_at);
CREATE INDEX idx_content_reports_target
    ON content_reports(target_type, target_id);
