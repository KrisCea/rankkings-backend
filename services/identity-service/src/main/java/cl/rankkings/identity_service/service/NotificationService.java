package cl.rankkings.identity_service.service;

import cl.rankkings.identity_service.dto.IdentityDtos.FavoriteActivityInput;
import cl.rankkings.identity_service.dto.IdentityDtos.ModerationDeletionNoticeInput;
import cl.rankkings.identity_service.dto.IdentityDtos.NotificationInbox;
import cl.rankkings.identity_service.dto.IdentityDtos.NotificationItem;
import cl.rankkings.identity_service.dto.IdentityDtos.NotificationPreferences;
import cl.rankkings.identity_service.dto.IdentityDtos.UserSummary;
import cl.rankkings.identity_service.model.Account;
import cl.rankkings.identity_service.model.FavoriteRelation;
import cl.rankkings.identity_service.model.NotificationPreference;
import cl.rankkings.identity_service.model.UserNotification;
import cl.rankkings.identity_service.repository.AccountRepository;
import cl.rankkings.identity_service.repository.FavoriteRepository;
import cl.rankkings.identity_service.repository.NotificationPreferenceRepository;
import cl.rankkings.identity_service.repository.UserNotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {
    private final AccountRepository accounts;
    private final FavoriteRepository favorites;
    private final NotificationPreferenceRepository preferences;
    private final UserNotificationRepository notifications;
    private final SessionService sessions;

    @Transactional(readOnly = true)
    public NotificationPreferences getPreferences(String cookie) {
        String userId = sessions.requireAccount(cookie).getId();
        return preferences.findById(userId)
                .map(value -> new NotificationPreferences(value.isPostsEnabled(), value.isReviewsEnabled()))
                .orElseGet(() -> new NotificationPreferences(true, true));
    }

    @Transactional
    public NotificationPreferences updatePreferences(NotificationPreferences input, String cookie) {
        String userId = sessions.requireAccount(cookie).getId();
        NotificationPreference preference = preferences.findById(userId).orElseGet(() -> {
            NotificationPreference created = new NotificationPreference();
            created.setUserId(userId);
            return created;
        });
        preference.setPostsEnabled(input.postsEnabled());
        preference.setReviewsEnabled(input.reviewsEnabled());
        preferences.save(preference);
        return input;
    }

    @Transactional(readOnly = true)
    public NotificationInbox inbox(String cookie) {
        String userId = sessions.requireAccount(cookie).getId();
        List<NotificationItem> items = notifications.findTop50ByRecipientIdOrderByCreatedAtDesc(userId).stream()
                .map(this::present)
                .toList();
        return new NotificationInbox(items, notifications.countByRecipientIdAndReadAtIsNull(userId));
    }

    @Transactional
    public void markRead(String notificationId, String cookie) {
        String userId = sessions.requireAccount(cookie).getId();
        UserNotification notification = notifications.findById(notificationId)
                .filter(value -> userId.equals(value.getRecipientId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notificación no encontrada"));
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
            notifications.save(notification);
        }
    }

    @Transactional
    public void markAllRead(String cookie) {
        String userId = sessions.requireAccount(cookie).getId();
        Instant now = Instant.now();
        notifications.findByRecipientIdAndReadAtIsNull(userId)
                .forEach(notification -> notification.setReadAt(now));
    }

    @Transactional
    public void notifyFavoriteActivity(FavoriteActivityInput input, String key) {
        sessions.requireInternal(key);
        List<FavoriteRelation> relations = favorites.findByFavoriteUserId(input.actorId());
        if (relations.isEmpty()) {
            return;
        }

        for (FavoriteRelation relation : relations) {
            NotificationPreference preference = preferences.findById(relation.getUserId()).orElse(null);
            boolean enabled = preference == null
                    || ("post".equals(input.activityType()) && preference.isPostsEnabled())
                    || ("review".equals(input.activityType()) && preference.isReviewsEnabled());
            if (!enabled || notifications.existsByRecipientIdAndActivityTypeAndActivityId(
                    relation.getUserId(), input.activityType(), input.activityId())) {
                continue;
            }
            UserNotification notification = new UserNotification();
            notification.setId(UUID.randomUUID().toString());
            notification.setRecipientId(relation.getUserId());
            notification.setActorId(input.actorId());
            notification.setActivityType(input.activityType());
            notification.setActivityId(input.activityId());
            notification.setPostId(input.postId());
            notification.setItemId(input.itemId());
            notification.setItemTitle(input.itemTitle());
            notifications.save(notification);
        }
    }

    @Transactional
    public void notifyModerationDeletion(ModerationDeletionNoticeInput input, String key) {
        sessions.requireInternal(key);
        String activityId = input.contentType() + ":" + input.contentId();
        if (notifications.existsByRecipientIdAndActivityTypeAndActivityId(
                input.recipientId(), "moderation-deletion", activityId)) {
            return;
        }
        UserNotification notification = new UserNotification();
        notification.setId(UUID.randomUUID().toString());
        notification.setRecipientId(input.recipientId());
        notification.setActorId(input.moderatorId());
        notification.setActivityType("moderation-deletion");
        notification.setActivityId(activityId);
        notification.setModerationReason(input.reason().trim());
        notification.setCreatedAt(Instant.now());
        notifications.save(notification);
    }

    private NotificationItem present(UserNotification notification) {
        Account account = accounts.findById(notification.getActorId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Autor de notificación no encontrado"));
        UserSummary actor = new UserSummary(
                account.getId(),
                account.getUsername(),
                account.getDisplayName(),
                account.getAvatarUrl() == null
                        ? "https://api.dicebear.com/9.x/identicon/svg?seed=" + account.getId()
                        : account.getAvatarUrl(),
                account.getAccountType(),
                "verified".equals(account.getVerificationStatus())
        );
        return new NotificationItem(
                notification.getId(),
                notification.getActivityType(),
                actor,
                notification.getPostId(),
                notification.getItemId(),
                notification.getItemTitle(),
                notification.getModerationReason(),
                notification.getCreatedAt().toString(),
                notification.getReadAt() == null ? null : notification.getReadAt().toString()
        );
    }
}
