package cl.rankkings.identity_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "user_notifications", uniqueConstraints = @UniqueConstraint(
        columnNames = {"recipient_id", "activity_type", "activity_id"}))
@Getter
@Setter
public class UserNotification {
    @Id
    private String id;

    @Column(name = "recipient_id", nullable = false)
    private String recipientId;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(name = "activity_type", nullable = false, length = 20)
    private String activityType;

    @Column(name = "activity_id", nullable = false)
    private String activityId;

    @Column(name = "post_id", nullable = false)
    private String postId;

    @Column(name = "item_id", nullable = false)
    private String itemId;

    @Column(name = "item_title", nullable = false, length = 500)
    private String itemTitle;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "read_at")
    private Instant readAt;
}
