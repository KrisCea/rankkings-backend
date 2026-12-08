package cl.rankkings.social_service.controller;

import cl.rankkings.social_service.dto.SocialDtos.NewCommentInput;
import cl.rankkings.social_service.dto.SocialDtos.NewPostInput;
import cl.rankkings.social_service.dto.SocialDtos.NewReviewInput;
import cl.rankkings.social_service.dto.SocialDtos.RatingInput;
import cl.rankkings.social_service.dto.SocialDtos.ShareInput;
import cl.rankkings.social_service.dto.SocialDtos.ExternalMediaInput;
import cl.rankkings.social_service.dto.SocialDtos.ImageUploadInput;
import cl.rankkings.social_service.dto.SocialDtos.ModerationRejectionInput;
import cl.rankkings.social_service.dto.SocialDtos.ModerationDeletionInput;
import cl.rankkings.social_service.dto.SocialDtos.AiCommentAnalysisInput;
import cl.rankkings.social_service.dto.SocialDtos.AiCommentReviewInput;
import cl.rankkings.social_service.dto.ReportDtos.CreateReportInput;
import cl.rankkings.social_service.dto.ReportDtos.ReportQueueItem;
import cl.rankkings.social_service.dto.ReportDtos.ReviewReportInput;
import cl.rankkings.social_service.service.ReportService;
import cl.rankkings.social_service.service.PostMediaService;
import cl.rankkings.social_service.service.SocialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
public class SocialController {
    private final SocialService socialService;
    private final PostMediaService postMediaService;
    private final ReportService reportService;

    @GetMapping("/posts")
    public List<Map<String, Object>> feed(
            @RequestHeader(value = "X-User-Id", required = false) String viewerId,
            @RequestHeader(value = "X-Favorite-User-Ids", required = false) String favoriteIds
    ) {
        return socialService.feed(viewerId, parseFavoriteIds(favoriteIds));
    }

    @GetMapping("/posts/featured")
    public List<Map<String, Object>> featured(
            @RequestHeader(value = "X-User-Id", required = false) String viewerId,
            @RequestHeader(value = "X-Favorite-User-Ids", required = false) String favoriteIds
    ) {
        return socialService.featured(viewerId, parseFavoriteIds(favoriteIds));
    }

    private Set<String> parseFavoriteIds(String favoriteIds) {
        if (favoriteIds == null || favoriteIds.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(favoriteIds.split(","))
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }

    @GetMapping("/admin/moderation")
    public Map<String, Object> moderationQueue(
            @RequestParam(defaultValue = "pending") String status,
            @RequestParam(defaultValue = "all") String type,
            @RequestParam(defaultValue = "25") int limit,
            @RequestParam(required = false) String cursor,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.moderationQueue(status, type, limit, cursor, viewerId);
    }

    @PostMapping("/admin/moderation/{type}/{id}/approve")
    public Map<String, Object> approveModeration(
            @PathVariable String type,
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.decideModeration(type, id, true, null, viewerId);
    }

    @PostMapping("/admin/moderation/{type}/{id}/reject")
    public Map<String, Object> rejectModeration(
            @PathVariable String type,
            @PathVariable String id,
            @Valid @RequestBody ModerationRejectionInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.decideModeration(type, id, false, input.reason(), viewerId);
    }

    @GetMapping("/admin/moderation/ai-comments")
    public Map<String, Object> aiFlaggedComments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int limit,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.aiFlaggedComments(page, limit, viewerId);
    }

    @PostMapping("/admin/moderation/ai-comments/{id}/review")
    public Map<String, Object> reviewAiFlaggedComment(
            @PathVariable String id,
            @Valid @RequestBody AiCommentReviewInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.reviewAiFlaggedComment(id, input, viewerId);
    }

    @GetMapping("/internal/ai/moderation/comments")
    @Operation(
            summary = "Obtener comentarios y reseñas pendientes de análisis",
            description = "Endpoint privado del consumidor IA. Requiere AI_MODERATION_SERVICE_KEY mediante el encabezado X-Internal-Key.",
            security = @SecurityRequirement(name = "aiServiceKey")
    )
    public List<Map<String, Object>> pendingAiComments(
            @RequestParam(defaultValue = "25") int limit,
            @RequestHeader(value = "X-Internal-Key", required = false) String key
    ) {
        return socialService.pendingAiComments(limit, key);
    }

    @PutMapping("/internal/ai/moderation/comments/{id}/analysis")
    @Operation(
            summary = "Registrar el resultado del análisis de un comentario",
            description = "Endpoint privado del consumidor IA. Requiere AI_MODERATION_SERVICE_KEY mediante el encabezado X-Internal-Key.",
            security = @SecurityRequirement(name = "aiServiceKey")
    )
    public Map<String, Object> recordAiCommentAnalysis(
            @PathVariable String id,
            @Valid @RequestBody AiCommentAnalysisInput input,
            @RequestHeader(value = "X-Internal-Key", required = false) String key
    ) {
        return socialService.recordAiCommentAnalysis(id, input, key);
    }

    @GetMapping("/admin/reports")
    public Map<String, Object> reportQueue(
            @RequestParam(defaultValue = "pending") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return reportService.queue(status, page, viewerId);
    }

    @PostMapping("/admin/reports/{reportId}/review")
    public ReportQueueItem reviewReport(
            @PathVariable String reportId,
            @Valid @RequestBody ReviewReportInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return reportService.review(reportId, input, viewerId);
    }

    @PostMapping("/reports/posts/{postId}")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportQueueItem reportPost(
            @PathVariable String postId,
            @Valid @RequestBody CreateReportInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return reportService.reportPost(postId, input, viewerId);
    }

    @PostMapping("/reports/comments/{commentId}")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportQueueItem reportComment(
            @PathVariable String commentId,
            @Valid @RequestBody CreateReportInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return reportService.reportComment(commentId, input, viewerId);
    }

    @PostMapping("/reports/accounts/{accountId}")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportQueueItem reportAccount(
            @PathVariable String accountId,
            @Valid @RequestBody CreateReportInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return reportService.reportAccount(accountId, input, viewerId);
    }

    @GetMapping("/posts/{id}")
    public Map<String, Object> get(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.getPost(id, viewerId);
    }

    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePost(
            @PathVariable String id,
            @Valid @RequestBody(required = false) ModerationDeletionInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        socialService.deletePost(id, viewerId, input == null ? null : input.reason());
    }

    @GetMapping("/posts/by-item/{itemId}")
    public Map<String, Object> itemPost(
            @PathVariable String itemId,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.getItemPost(itemId, viewerId);
    }

    @GetMapping("/users/{username}/posts")
    public List<Map<String, Object>> userPosts(
            @PathVariable String username,
            @RequestParam String kind,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.userPosts(username, kind, viewerId);
    }

    @GetMapping("/items/{itemId}/reviews")
    public List<Map<String, Object>> reviews(
            @PathVariable String itemId,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.itemReviews(itemId, viewerId);
    }

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(
            @Valid @RequestBody NewPostInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.createPost(input, viewerId);
    }

    @PostMapping("/posts/{id}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> review(
            @PathVariable String id,
            @Valid @RequestBody NewReviewInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.addReview(id, input, viewerId);
    }

    @DeleteMapping("/posts/{postId}/reviews/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReview(
            @PathVariable String postId,
            @PathVariable String reviewId,
            @Valid @RequestBody(required = false) ModerationDeletionInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        socialService.deleteReview(postId, reviewId, viewerId, input == null ? null : input.reason());
    }

    @PostMapping("/posts/{id}/media/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> prepareImageUpload(
            @PathVariable String id,
            @Valid @RequestBody ImageUploadInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return postMediaService.prepareImageUpload(id, input, viewerId);
    }

    @PostMapping("/posts/{id}/media/{mediaId}/complete")
    public Map<String, Object> confirmImageUpload(
            @PathVariable String id,
            @PathVariable String mediaId,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        postMediaService.confirmImageUpload(id, mediaId, viewerId);
        return socialService.getPost(id, viewerId);
    }

    @GetMapping("/posts/{id}/media/{mediaId}/content")
    public ResponseEntity<Void> mediaContent(
            @PathVariable String id,
            @PathVariable String mediaId,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(postMediaService.mediaContentUrl(id, mediaId, viewerId)))
                .build();
    }

    @PostMapping("/posts/{id}/media/external")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> addExternalMedia(
            @PathVariable String id,
            @Valid @RequestBody ExternalMediaInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return postMediaService.addExternalMedia(id, input, viewerId);
    }

    @DeleteMapping("/posts/{id}/media/{mediaId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMedia(
            @PathVariable String id,
            @PathVariable String mediaId,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        postMediaService.deleteMedia(id, mediaId, viewerId);
    }

    @PostMapping("/posts/{id}/vote")
    public Map<String, Object> vote(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.toggleVote(id, viewerId);
    }

    @PutMapping("/posts/{id}/rating")
    public Map<String, Object> rating(
            @PathVariable String id,
            @Valid @RequestBody RatingInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.rate(id, input, viewerId);
    }

    @DeleteMapping("/posts/{id}/rating")
    public Map<String, Object> unrate(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.removeRating(id, viewerId);
    }

    @PostMapping("/posts/{id}/share")
    public Map<String, Object> share(
            @PathVariable String id,
            @Valid @RequestBody ShareInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.share(id, input, viewerId);
    }

    @GetMapping("/posts/{id}/comments")
    public List<Map<String, Object>> comments(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.comments(id, viewerId);
    }

    @GetMapping("/posts/{id}/comments/ai-flagged")
    public List<Map<String, Object>> aiFlaggedCommentsForPost(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.aiFlaggedCommentsForPost(id, viewerId);
    }

    @PostMapping("/posts/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> comment(
            @PathVariable String id,
            @Valid @RequestBody NewCommentInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.addComment(id, input, viewerId);
    }

    @DeleteMapping("/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(
            @PathVariable String id,
            @Valid @RequestBody(required = false) ModerationDeletionInput input,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        socialService.deleteComment(id, viewerId, input == null ? null : input.reason());
    }

    @PostMapping("/comments/{id}/like")
    public Map<String, Object> like(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", required = false) String viewerId
    ) {
        return socialService.toggleCommentLike(id, viewerId);
    }

    @GetMapping("/internal/users/{id}/posts/count")
    public Map<String, Long> count(
            @PathVariable String id,
            @RequestHeader(value = "X-Internal-Key", required = false) String key
    ) {
        return socialService.countPostsByAuthor(id, key);
    }
}
