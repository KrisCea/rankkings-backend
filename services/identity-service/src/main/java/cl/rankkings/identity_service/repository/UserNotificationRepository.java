package cl.rankkings.identity_service.repository;

import cl.rankkings.identity_service.model.UserNotification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserNotificationRepository extends JpaRepository<UserNotification, String> {
    boolean existsByRecipientIdAndActivityTypeAndActivityId(String recipientId, String activityType, String activityId);
    List<UserNotification> findTop50ByRecipientIdOrderByCreatedAtDesc(String recipientId);
    List<UserNotification> findByRecipientIdAndReadAtIsNull(String recipientId);
    long countByRecipientIdAndReadAtIsNull(String recipientId);
}
