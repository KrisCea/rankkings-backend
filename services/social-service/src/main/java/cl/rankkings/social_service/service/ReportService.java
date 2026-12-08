package cl.rankkings.social_service.service;

import cl.rankkings.social_service.client.IdentityServiceClient;
import cl.rankkings.social_service.dto.ReportDtos.CreateReportInput;
import cl.rankkings.social_service.dto.ReportDtos.ReportQueueItem;
import cl.rankkings.social_service.dto.ReportDtos.ReviewReportInput;
import cl.rankkings.social_service.model.ContentReport;
import cl.rankkings.social_service.model.PostComment;
import cl.rankkings.social_service.model.SocialPost;
import cl.rankkings.social_service.repository.CommentRepository;
import cl.rankkings.social_service.repository.ContentReportRepository;
import cl.rankkings.social_service.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReportService {
    private static final List<String> QUEUE_STATUSES = List.of("pending", "reviewed", "dismissed");

    private final ContentReportRepository reports;
    private final CommentRepository comments;
    private final PostRepository posts;
    private final IdentityServiceClient identityClient;

    @Transactional
    public ReportQueueItem reportPost(String postId, CreateReportInput input, String reporterId) {
        String currentUserId = requireUser(reporterId);
        SocialPost post = posts.findById(postId)
                .filter(value -> "approved".equals(value.getModerationStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada"));
        rejectSelfReport(currentUserId, post.getAuthorId());
        return toQueueItem(save(input, currentUserId, "post", postId));
    }

    @Transactional
    public ReportQueueItem reportAccount(String accountId, CreateReportInput input, String reporterId) {
        String currentUserId = requireUser(reporterId);
        identityClient.getUser(accountId);
        rejectSelfReport(currentUserId, accountId);
        return toQueueItem(save(input, currentUserId, "account", accountId));
    }

    @Transactional
    public ReportQueueItem reportComment(String commentId, CreateReportInput input, String reporterId) {
        String currentUserId = requireUser(reporterId);
        PostComment comment = comments.findByIdAndDeletedAtIsNull(commentId)
                .filter(value -> "comment".equals(value.getKind())
                        && "approved".equals(value.getModerationStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado"));
        posts.findById(comment.getPostId())
                .filter(value -> "approved".equals(value.getModerationStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada"));
        rejectSelfReport(currentUserId, comment.getAuthorId());
        return toQueueItem(save(input, currentUserId, "comment", commentId));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> queue(String status, int page, String viewerId) {
        requireModerator(viewerId);
        if (!QUEUE_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado de reporte inválido");
        }
        if (page < 0 || page > 10000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Página inválida");
        }

        var result = reports.findByStatusOrderBySubmittedAtDesc(status, PageRequest.of(page, 50));
        return Map.of(
                "items", result.getContent().stream().map(this::toQueueItem).toList(),
                "page", Map.of(
                        "number", result.getNumber(),
                        "totalPages", result.getTotalPages(),
                        "hasMore", result.hasNext()
                )
        );
    }

    @Transactional
    public ReportQueueItem review(String reportId, ReviewReportInput input, String reviewerId) {
        requireModerator(reviewerId);
        ContentReport report = reports.findByIdForUpdate(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reporte no encontrado"));
        if (!"pending".equals(report.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El reporte ya fue revisado");
        }
        report.setStatus(input.decision());
        report.setResolutionNote(input.note().trim());
        report.setReviewedAt(Instant.now());
        report.setReviewedBy(reviewerId);
        return toQueueItem(reports.save(report));
    }

    private ContentReport save(CreateReportInput input, String reporterId, String targetType, String targetId) {
        if (reports.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                reporterId, targetType, targetId, "pending")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya enviaste un reporte pendiente para este contenido");
        }
        ContentReport report = new ContentReport();
        report.setId(UUID.randomUUID().toString());
        report.setReporterId(reporterId);
        report.setTargetType(targetType);
        report.setTargetId(targetId);
        report.setCategory(input.category());
        report.setDetails(input.details() == null || input.details().isBlank() ? null : input.details().trim());
        report.setSubmittedAt(Instant.now());
        return reports.save(report);
    }

    private ReportQueueItem toQueueItem(ContentReport report) {
        JsonNode reporter = identityClient.getUser(report.getReporterId());
        String targetLabel = switch (report.getTargetType()) {
            case "account" -> "Cuenta no disponible";
            case "comment" -> "Comentario no disponible";
            default -> "Publicación no disponible";
        };
        String targetUsername = null;
        String targetAuthorUsername = null;
        String targetPostId = null;
        if ("account".equals(report.getTargetType())) {
            JsonNode target = findUser(report.getTargetId());
            if (target != null) {
                targetLabel = target.path("displayName").asString(target.path("username").asString("Cuenta"));
                targetUsername = target.path("username").asString(null);
            }
        } else if ("comment".equals(report.getTargetType())) {
            PostComment comment = comments.findById(report.getTargetId()).orElse(null);
            if (comment != null) {
                targetLabel = comment.getText();
                targetPostId = comment.getPostId();
                JsonNode author = findUser(comment.getAuthorId());
                if (author != null) {
                    targetAuthorUsername = author.path("username").asString(null);
                }
            }
        } else {
            SocialPost post = posts.findById(report.getTargetId()).orElse(null);
            if (post != null) {
                targetLabel = post.getCaption().isBlank() ? "Publicación" : post.getCaption();
                JsonNode author = findUser(post.getAuthorId());
                if (author != null) {
                    targetAuthorUsername = author.path("username").asString(null);
                }
            }
        }
        String reviewerUsername = null;
        if (report.getReviewedBy() != null) {
            JsonNode reviewer = findUser(report.getReviewedBy());
            if (reviewer != null) {
                reviewerUsername = reviewer.path("username").asString(null);
            }
        }
        return new ReportQueueItem(
                report.getId(),
                report.getTargetType(),
                report.getTargetId(),
                targetPostId,
                targetLabel,
                targetUsername,
                targetAuthorUsername,
                report.getCategory(),
                report.getDetails(),
                report.getStatus(),
                report.getSubmittedAt().toString(),
                reporter.path("username").asString(""),
                report.getReviewedAt() == null ? null : report.getReviewedAt().toString(),
                reviewerUsername,
                report.getResolutionNote()
        );
    }

    private JsonNode findUser(String userId) {
        try {
            return identityClient.getUser(userId);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return null;
            }
            throw exception;
        }
    }

    private void requireModerator(String userId) {
        JsonNode user = identityClient.getUser(requireUser(userId));
        String role = user.path("role").asString("");
        if (!"admin".equals(role) && !"moderator".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere rol de moderador o administrador");
        }
    }

    private String requireUser(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Inicia sesión");
        }
        return userId;
    }

    private void rejectSelfReport(String reporterId, String targetOwnerId) {
        if (reporterId.equals(targetOwnerId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes reportar tu propia cuenta o publicación");
        }
    }
}
