package cl.rankkings.social_service.service;

import cl.rankkings.social_service.client.IdentityServiceClient;
import cl.rankkings.social_service.dto.ReportDtos.CreateReportInput;
import cl.rankkings.social_service.dto.ReportDtos.ReviewReportInput;
import cl.rankkings.social_service.model.ContentReport;
import cl.rankkings.social_service.model.PostComment;
import cl.rankkings.social_service.model.SocialPost;
import cl.rankkings.social_service.repository.CommentRepository;
import cl.rankkings.social_service.repository.ContentReportRepository;
import cl.rankkings.social_service.repository.PostRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    @Mock private ContentReportRepository reports;
    @Mock private CommentRepository comments;
    @Mock private PostRepository posts;
    @Mock private IdentityServiceClient identity;
    @InjectMocks private ReportService reportService;

    @Test
    void acceptsPostReportAndKeepsReporterPrivateFromTargetDetails() throws Exception {
        SocialPost post = post();
        when(posts.findById("post-1")).thenReturn(Optional.of(post));
        when(reports.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                "reporter-1", "post", "post-1", "pending")).thenReturn(false);
        when(reports.save(any(ContentReport.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(identity.getUser("reporter-1")).thenReturn(user("{\"username\":\"reporter\"}"));
        when(identity.getUser("author-1")).thenReturn(user("{\"username\":\"author\"}"));

        var result = reportService.reportPost(
                "post-1", new CreateReportInput("spam", "Repeated links."), "reporter-1");

        assertEquals("pending", result.status());
        assertEquals("post", result.targetType());
        assertEquals("Repeated links.", result.details());
        assertEquals("reporter", result.reporterUsername());
        assertEquals("author", result.targetAuthorUsername());
        verify(reports).save(any(ContentReport.class));
    }

    @Test
    void preventsDuplicatePendingReportFromSameAccount() {
        when(posts.findById("post-1")).thenReturn(Optional.of(post()));
        when(reports.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                "reporter-1", "post", "post-1", "pending")).thenReturn(true);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> reportService.reportPost("post-1", new CreateReportInput("spam", null), "reporter-1"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void preventsReportingOwnAccount() throws Exception {
        when(identity.getUser("user-1")).thenReturn(user("{\"username\":\"self\"}"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> reportService.reportAccount("user-1", new CreateReportInput("other", null), "user-1"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void acceptsCommentReportsAndIncludesPostContext() throws Exception {
        PostComment comment = comment();
        when(comments.findByIdAndDeletedAtIsNull("comment-1")).thenReturn(Optional.of(comment));
        when(comments.findById("comment-1")).thenReturn(Optional.of(comment));
        when(posts.findById("post-1")).thenReturn(Optional.of(post()));
        when(reports.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                "reporter-1", "comment", "comment-1", "pending")).thenReturn(false);
        when(reports.save(any(ContentReport.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(identity.getUser("reporter-1")).thenReturn(user("{\"username\":\"reporter\"}"));
        when(identity.getUser("author-1")).thenReturn(user("{\"username\":\"author\"}"));

        var result = reportService.reportComment(
                "comment-1", new CreateReportInput("harassment", "Threatening reply."), "reporter-1");

        assertEquals("comment", result.targetType());
        assertEquals("post-1", result.targetPostId());
        assertEquals("Unacceptable reply", result.targetLabel());
        assertEquals("author", result.targetAuthorUsername());
        assertEquals("reporter", result.reporterUsername());
    }

    @Test
    void preventsReportingOwnComment() throws Exception {
        when(comments.findByIdAndDeletedAtIsNull("comment-1")).thenReturn(Optional.of(comment()));
        when(posts.findById("post-1")).thenReturn(Optional.of(post()));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> reportService.reportComment(
                        "comment-1", new CreateReportInput("other", null), "author-1"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void permitsModeratorToReviewAndRecordResolution() throws Exception {
        ContentReport report = report();
        when(identity.getUser("moderator-1")).thenReturn(user("{\"role\":\"moderator\",\"username\":\"mod\"}"));
        when(reports.findByIdForUpdate("report-1")).thenReturn(Optional.of(report));
        when(reports.save(report)).thenReturn(report);
        when(identity.getUser("reporter-1")).thenReturn(user("{\"username\":\"reporter\"}"));
        when(identity.getUser("target-1")).thenReturn(user("{\"username\":\"target\",\"displayName\":\"Target\"}"));

        var result = reportService.review("report-1", new ReviewReportInput("reviewed", "Se revisó el caso."), "moderator-1");

        assertEquals("reviewed", result.status());
        assertEquals("Se revisó el caso.", result.resolutionNote());
        assertEquals("mod", result.reviewerUsername());
        assertTrue(report.getReviewedAt() != null);
    }

    @Test
    void deniesRegularUserAccessToReportQueue() throws Exception {
        when(identity.getUser("user-1")).thenReturn(user("{\"role\":\"user\"}"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> reportService.queue("pending", 0, "user-1"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    private JsonNode user(String json) throws Exception {
        return mapper.readTree(json);
    }

    private SocialPost post() {
        SocialPost post = new SocialPost();
        post.setId("post-1");
        post.setAuthorId("author-1");
        post.setItemId("item-1");
        post.setKind("item");
        post.setCaption("Caption");
        post.setModerationStatus("approved");
        return post;
    }

    private ContentReport report() {
        ContentReport report = new ContentReport();
        report.setId("report-1");
        report.setReporterId("reporter-1");
        report.setTargetType("account");
        report.setTargetId("target-1");
        report.setCategory("impersonation");
        report.setStatus("pending");
        report.setSubmittedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return report;
    }

    private PostComment comment() {
        PostComment comment = new PostComment();
        comment.setId("comment-1");
        comment.setPostId("post-1");
        comment.setAuthorId("author-1");
        comment.setText("Unacceptable reply");
        comment.setModerationStatus("approved");
        return comment;
    }
}
