package cl.rankkings.identity_service.service;

import cl.rankkings.identity_service.dto.IdentityDtos.FavoriteActivityInput;
import cl.rankkings.identity_service.dto.IdentityDtos.ModerationDeletionNoticeInput;
import cl.rankkings.identity_service.model.Account;
import cl.rankkings.identity_service.model.FavoriteRelation;
import cl.rankkings.identity_service.model.NotificationPreference;
import cl.rankkings.identity_service.repository.AccountRepository;
import cl.rankkings.identity_service.repository.FavoriteRepository;
import cl.rankkings.identity_service.repository.NotificationPreferenceRepository;
import cl.rankkings.identity_service.repository.UserNotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationServiceTest {
    private FavoriteRepository favorites;
    private NotificationPreferenceRepository preferences;
    private UserNotificationRepository notifications;
    private SessionService sessions;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        favorites = mock(FavoriteRepository.class);
        preferences = mock(NotificationPreferenceRepository.class);
        notifications = mock(UserNotificationRepository.class);
        sessions = mock(SessionService.class);
        service = new NotificationService(
                mock(AccountRepository.class), favorites, preferences, notifications, sessions);
    }

    @Test
    void createsOnlyEnabledFavoriteActivityNotificationsAndIgnoresRetries() {
        FavoriteRelation relation = favorite("reader-1");
        NotificationPreference preference = new NotificationPreference();
        preference.setUserId("reader-1");
        preference.setPostsEnabled(true);
        preference.setReviewsEnabled(false);
        when(favorites.findByFavoriteUserId("creator-1")).thenReturn(List.of(relation));
        when(preferences.findById("reader-1")).thenReturn(Optional.of(preference));

        service.notifyFavoriteActivity(activity("post", "post-1"), "trusted-key");
        service.notifyFavoriteActivity(activity("review", "review-1"), "trusted-key");
        when(notifications.existsByRecipientIdAndActivityTypeAndActivityId("reader-1", "post", "post-1"))
                .thenReturn(true);
        service.notifyFavoriteActivity(activity("post", "post-1"), "trusted-key");

        verify(sessions, org.mockito.Mockito.times(3)).requireInternal("trusted-key");
        verify(notifications).save(any());
        verify(notifications, never()).save(org.mockito.ArgumentMatchers.argThat(
                notification -> "review".equals(notification.getActivityType())));
    }

    @Test
    void enablesBothNotificationTypesByDefaultForExistingUsers() {
        Account reader = new Account();
        reader.setId("reader-1");
        when(sessions.requireAccount("session-token")).thenReturn(reader);

        var result = service.getPreferences("session-token");

        assertTrue(result.postsEnabled());
        assertTrue(result.reviewsEnabled());
        verify(preferences).findById("reader-1");
    }

    @Test
    void storesModerationDeletionReasonAndIgnoresDeliveryRetries() {
        ModerationDeletionNoticeInput notice = new ModerationDeletionNoticeInput(
                "author-1", "moderator-1", "comment", "comment-42", "Acoso o insultos");

        service.notifyModerationDeletion(notice, "trusted-key");
        when(notifications.existsByRecipientIdAndActivityTypeAndActivityId(
                "author-1", "moderation-deletion", "comment:comment-42")).thenReturn(true);
        service.notifyModerationDeletion(notice, "trusted-key");

        var saved = org.mockito.ArgumentCaptor.forClass(
                cl.rankkings.identity_service.model.UserNotification.class);
        verify(notifications).save(saved.capture());
        assertEquals("moderation-deletion", saved.getValue().getActivityType());
        assertEquals("Acoso o insultos", saved.getValue().getModerationReason());
        assertEquals("moderator-1", saved.getValue().getActorId());
        verify(sessions, org.mockito.Mockito.times(2)).requireInternal("trusted-key");
    }

    private FavoriteRelation favorite(String userId) {
        FavoriteRelation relation = new FavoriteRelation();
        relation.setId("favorite-1");
        relation.setUserId(userId);
        relation.setFavoriteUserId("creator-1");
        return relation;
    }

    private FavoriteActivityInput activity(String type, String id) {
        return new FavoriteActivityInput("creator-1", type, id, "post-1", "item-1", "A work");
    }
}
