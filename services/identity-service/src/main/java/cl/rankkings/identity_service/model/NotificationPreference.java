package cl.rankkings.identity_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "notification_preferences")
@Getter
@Setter
public class NotificationPreference {
    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "posts_enabled", nullable = false)
    private boolean postsEnabled = true;

    @Column(name = "reviews_enabled", nullable = false)
    private boolean reviewsEnabled = true;
}
