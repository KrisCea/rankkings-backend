CREATE TABLE user_favorites (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL,
    favorite_user_id VARCHAR(36) NOT NULL,
    CONSTRAINT uk_user_favorites_pair UNIQUE (user_id, favorite_user_id)
);

CREATE INDEX idx_user_favorites_target ON user_favorites (favorite_user_id);

CREATE TABLE notification_preferences (
    user_id VARCHAR(36) PRIMARY KEY,
    posts_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    reviews_enabled BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE user_notifications (
    id VARCHAR(36) PRIMARY KEY,
    recipient_id VARCHAR(36) NOT NULL,
    actor_id VARCHAR(36) NOT NULL,
    activity_type VARCHAR(20) NOT NULL,
    activity_id VARCHAR(36) NOT NULL,
    post_id VARCHAR(36) NOT NULL,
    item_id VARCHAR(36) NOT NULL,
    item_title VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uk_user_notification_activity UNIQUE (recipient_id, activity_type, activity_id)
);

CREATE INDEX idx_user_notifications_inbox ON user_notifications (recipient_id, created_at DESC);
