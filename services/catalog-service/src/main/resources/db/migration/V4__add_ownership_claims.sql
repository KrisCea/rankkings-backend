ALTER TABLE rankable_items
    ADD COLUMN ownership_status VARCHAR(20) NOT NULL DEFAULT 'unclaimed',
    ADD COLUMN monetization_owner_id VARCHAR(255);

CREATE TABLE ownership_claims (
    id VARCHAR(255) PRIMARY KEY,
    item_id VARCHAR(255) NOT NULL,
    claimant_id VARCHAR(255) NOT NULL,
    ownership_type VARCHAR(20) NOT NULL,
    contact_email VARCHAR(254) NOT NULL,
    official_link VARCHAR(2048),
    explanation TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    reviewed_by VARCHAR(255),
    review_reason TEXT
);

CREATE INDEX idx_ownership_claim_status ON ownership_claims(status, requested_at);
CREATE INDEX idx_ownership_claim_item ON ownership_claims(item_id, status);
