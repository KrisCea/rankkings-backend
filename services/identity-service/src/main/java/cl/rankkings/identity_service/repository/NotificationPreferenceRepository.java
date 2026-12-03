package cl.rankkings.identity_service.repository;

import cl.rankkings.identity_service.model.NotificationPreference;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, String> {
}
