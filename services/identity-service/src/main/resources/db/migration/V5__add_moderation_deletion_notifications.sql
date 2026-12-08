ALTER TABLE user_notifications
    ALTER COLUMN post_id DROP NOT NULL,
    ALTER COLUMN item_id DROP NOT NULL,
    ALTER COLUMN item_title DROP NOT NULL,
    ADD COLUMN moderation_reason VARCHAR(1000);
