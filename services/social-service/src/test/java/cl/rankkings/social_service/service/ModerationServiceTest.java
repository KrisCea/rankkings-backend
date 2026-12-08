package cl.rankkings.social_service.service;

import cl.rankkings.social_service.client.CatalogServiceClient;
import cl.rankkings.social_service.client.IdentityServiceClient;
import cl.rankkings.social_service.dto.SocialDtos.AiCommentAnalysisInput;
import cl.rankkings.social_service.dto.SocialDtos.AiCommentReviewInput;
import cl.rankkings.social_service.model.PostComment;
import cl.rankkings.social_service.model.PostRating;
import cl.rankkings.social_service.model.SocialPost;
import cl.rankkings.social_service.repository.CommentRepository;
import cl.rankkings.social_service.repository.PostRepository;
import cl.rankkings.social_service.repository.RatingRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModerationServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    @Mock private PostRepository posts;
    @Mock private CommentRepository comments;
    @Mock private RatingRepository ratings;
    @Mock private PostMediaService postMediaService;
    @Mock private CatalogServiceClient catalogClient;
    @Mock private IdentityServiceClient identityClient;
    @InjectMocks private ModerationService moderationService;

    @BeforeEach
    void setInternalKey() {
        ReflectionTestUtils.setField(moderationService, "aiServiceKey", "model-key");
    }

    @Test
    void deniesQueueAccessToNonAdmins() throws Exception {
        identityServiceUser("user-1", "{\"role\":\"user\"}");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> moderationService.queue("pending", "all", 25, null, "user-1"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void rejectsMalformedCursors() throws Exception {
        identityServiceUser("admin-1", "{\"role\":\"admin\"}");
        when(posts.findByModerationStatusOrderByCreatedAtDesc("pending")).thenReturn(List.of());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> moderationService.queue("pending", "post", 25, "bm90LWFuLWluc3RhbnR8cG9zdHx4", "admin-1"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void moderatorCanAccessContentModerationQueue() throws Exception {
        identityServiceUser("moderator-1", "{\"role\":\"moderator\"}");
        when(posts.findByModerationStatusOrderByCreatedAtDesc("pending")).thenReturn(List.of());

        Map<String, Object> page = moderationService.queue("pending", "post", 25, null, "moderator-1");

        assertTrue(((List<?>) page.get("items")).isEmpty());
    }

    @Test
    void regularCommentsCannotBeApprovedOrRejectedFromTheGeneralQueue() throws Exception {
        identityServiceUser("admin-1", "{\"role\":\"admin\"}");

        ResponseStatusException queueError = assertThrows(ResponseStatusException.class,
                () -> moderationService.queue("pending", "comment", 25, null, "admin-1"));
        ResponseStatusException decisionError = assertThrows(ResponseStatusException.class,
                () -> moderationService.decide("comment", "comment-1", false, "reason", "admin-1"));

        assertEquals(HttpStatus.BAD_REQUEST, queueError.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, decisionError.getStatusCode());
    }

    @Test
    void returnsNestedDiscriminatedQueueItemsAndCursorPages() throws Exception {
        identityServiceUser("admin-1", "{\"role\":\"admin\"}");
        identityServiceUser("author-1", "{\"username\":\"author\"}");
        when(catalogClient.getItem("item-1", null)).thenReturn(mapper.readTree(
                "{\"id\":\"item-1\",\"title\":\"Album\",\"category\":\"music\",\"coverUrl\":null}"));
        SocialPost newer = post("post-new", "2026-01-02T00:00:00Z");
        SocialPost older = post("post-old", "2026-01-01T00:00:00Z");
        when(posts.findByModerationStatusOrderByCreatedAtDesc("pending")).thenReturn(List.of(older, newer));

        Map<String, Object> firstPage = moderationService.queue("pending", "post", 1, null, "admin-1");

        List<?> items = (List<?>) firstPage.get("items");
        Map<?, ?> first = assertInstanceOf(Map.class, items.get(0));
        assertEquals("post", first.get("type"));
        assertEquals("post-new", first.get("id"));
        assertEquals("author", ((Map<?, ?>) first.get("author")).get("username"));
        Map<?, ?> content = assertInstanceOf(Map.class, first.get("content"));
        assertEquals("Album", ((Map<?, ?>) content.get("item")).get("title"));
        Map<?, ?> page = assertInstanceOf(Map.class, firstPage.get("page"));
        assertTrue((Boolean) page.get("hasMore"));
        String cursor = (String) page.get("nextCursor");

        Map<String, Object> secondPage = moderationService.queue("pending", "post", 1, cursor, "admin-1");
        Map<?, ?> second = (Map<?, ?>) ((List<?>) secondPage.get("items")).get(0);
        assertEquals("post-old", second.get("id"));
        assertEquals(false, ((Map<?, ?>) secondPage.get("page")).get("hasMore"));
    }

    @Test
    void queuesAndApprovesPendingRankableItems() throws Exception {
        identityServiceUser("admin-1", "{\"role\":\"admin\",\"username\":\"moderator\"}");
        identityServiceUser("author-1", "{\"username\":\"author\"}");
        JsonNode pendingItem = mapper.readTree("""
                {
                  "id":"item-1",
                  "title":"Community Album",
                  "category":"music",
                  "description":"An independent release",
                  "coverUrl":null,
                  "postId":"post-1",
                  "moderationStatus":"pending",
                  "createdAt":"2026-01-03T00:00:00Z",
                  "uploadedBy":"author-1"
                }
                """);
        when(catalogClient.getModerationItems("pending")).thenReturn(List.of(pendingItem));

        Map<String, Object> page = moderationService.queue("pending", "item", 25, null, "admin-1");

        Map<?, ?> entry = (Map<?, ?>) ((List<?>) page.get("items")).getFirst();
        assertEquals("item", entry.get("type"));
        assertEquals("item-1", entry.get("id"));
        assertEquals("author", ((Map<?, ?>) entry.get("author")).get("username"));

        when(catalogClient.getItem("item-1", null)).thenReturn(pendingItem);
        Map<String, Object> decision = moderationService.decide("item", "item-1", true, null, "admin-1");

        assertEquals("approved", decision.get("status"));
        verify(catalogClient).updateItemModerationStatus(
                org.mockito.ArgumentMatchers.eq("item-1"),
                org.mockito.ArgumentMatchers.eq("post-1"),
                org.mockito.ArgumentMatchers.eq("approved"),
                org.mockito.ArgumentMatchers.eq("admin-1"),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.any(Instant.class));
    }

    @Test
    void onlyAddsReviewScoreToRatingsAfterApproval() throws Exception {
        identityServiceUser("admin-1", "{\"role\":\"admin\",\"username\":\"moderator\"}");
        PostComment review = new PostComment();
        review.setId("review-1");
        review.setPostId("post-1");
        review.setAuthorId("author-1");
        review.setKind("review");
        review.setText("Good");
        review.setAuthorScore(8.5);
        review.setModerationStatus("pending");
        when(comments.findByIdAndDeletedAtIsNullForUpdate("review-1")).thenReturn(Optional.of(review));
        PostRating currentRating = new PostRating();
        currentRating.setId("rating-1");
        currentRating.setPostId("post-1");
        currentRating.setUserId("author-1");
        currentRating.setScore(7.0);
        when(ratings.findByPostIdAndUserId("post-1", "author-1")).thenReturn(Optional.of(currentRating));
        when(posts.findById("post-1")).thenReturn(Optional.of(itemPost()));
        when(ratings.findByPostId("post-1")).thenReturn(List.of(currentRating));

        Map<String, Object> result = moderationService.decide("review", "review-1", true, null, "admin-1");

        assertEquals("approved", result.get("status"));
        assertEquals("approved", review.getModerationStatus());
        ArgumentCaptor<PostRating> rating = ArgumentCaptor.forClass(PostRating.class);
        verify(ratings).saveAndFlush(rating.capture());
        assertEquals(8.5, rating.getValue().getScore());
        verify(catalogClient).updateRatingStats("item-1", 8.5, 1);
    }

    @Test
    void modelCanReadNewCommentsAndStoreItsPrediction() {
        PostComment comment = new PostComment();
        comment.setId("comment-1");
        comment.setPostId("post-1");
        comment.setAuthorId("author-1");
        comment.setText("Potentially harmful content");
        comment.setCreatedAt(Instant.parse("2026-01-03T00:00:00Z"));
        when(comments.findByAiAnalysisStatusAndDeletedAtIsNullOrderByCreatedAtAsc(
                org.mockito.ArgumentMatchers.eq("pending"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(comment)));
        when(comments.findByIdAndDeletedAtIsNullForUpdate("comment-1")).thenReturn(Optional.of(comment));

        List<Map<String, Object>> pending = moderationService.pendingAiComments(25, "model-key");
        Map<String, Object> prediction = moderationService.recordAiCommentAnalysis(
                "comment-1",
                new AiCommentAnalysisInput(true, 0.94, "Potential harassment", "nlp-v1"),
                "model-key"
        );

        assertEquals("comment-1", pending.getFirst().get("id"));
        assertEquals("Potentially harmful content", pending.getFirst().get("text"));
        assertEquals(true, prediction.get("flagged"));
        assertEquals("completed", comment.getAiAnalysisStatus());
        assertEquals("pending", comment.getAiReviewStatus());
        assertEquals(0.94, comment.getAiConfidence());
    }

    @Test
    void flaggedCommentRequiresHumanDecisionAndCanBeDismissed() throws Exception {
        identityServiceUser("moderator-1", "{\"role\":\"moderator\"}");
        PostComment comment = new PostComment();
        comment.setId("comment-1");
        comment.setPostId("post-1");
        comment.setAuthorId("author-1");
        comment.setText("Safe content");
        comment.setModerationStatus("approved");
        comment.setAiFlagged(true);
        comment.setAiReviewStatus("pending");
        when(comments.findByIdAndDeletedAtIsNullForUpdate("comment-1")).thenReturn(Optional.of(comment));

        Map<String, Object> result = moderationService.reviewAiFlaggedComment(
                "comment-1",
                new AiCommentReviewInput("dismissed", null),
                "moderator-1"
        );

        assertEquals("dismissed", result.get("decision"));
        assertEquals("approved", comment.getModerationStatus());
        assertEquals("dismissed", comment.getAiReviewStatus());
        assertEquals("moderator-1", comment.getAiReviewedBy());
    }

    @Test
    void confirmedAiFlagIsRejectedOnlyAfterModeratorProvidesAReason() throws Exception {
        identityServiceUser("moderator-1", "{\"role\":\"moderator\"}");
        PostComment comment = new PostComment();
        comment.setId("comment-2");
        comment.setPostId("post-1");
        comment.setAuthorId("author-1");
        comment.setText("Flagged content");
        comment.setModerationStatus("approved");
        comment.setAiFlagged(true);
        comment.setAiReviewStatus("pending");
        when(comments.findByIdAndDeletedAtIsNullForUpdate("comment-2")).thenReturn(Optional.of(comment));

        moderationService.reviewAiFlaggedComment(
                "comment-2",
                new AiCommentReviewInput("confirmed", "Violación confirmada por moderación"),
                "moderator-1"
        );

        assertEquals("rejected", comment.getModerationStatus());
        assertEquals("confirmed", comment.getAiReviewStatus());
        assertEquals("moderator-1", comment.getModeratedBy());
        assertEquals("Violación confirmada por moderación", comment.getModerationReason());
    }

    @Test
    void internalModelQueueRejectsRequestsWithoutTheSharedKey() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> moderationService.pendingAiComments(25, "wrong-key"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    private SocialPost post(String id, String createdAt) {
        SocialPost post = new SocialPost();
        post.setId(id);
        post.setItemId("item-1");
        post.setAuthorId("author-1");
        post.setKind("item");
        post.setCaption("Caption");
        post.setCreatedAt(Instant.parse(createdAt));
        post.setModerationStatus("pending");
        return post;
    }

    private SocialPost itemPost() {
        SocialPost post = new SocialPost();
        post.setId("post-1");
        post.setItemId("item-1");
        post.setKind("item");
        return post;
    }

    private boolean identityServiceUser(String id, String json) throws Exception {
        when(identityClient.getUser(id)).thenReturn(mapper.readTree(json));
        return true;
    }
}
