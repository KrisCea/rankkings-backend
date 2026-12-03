package cl.rankkings.social_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "content_reports", indexes = {
        @Index(name = "idx_content_reports_status_submitted", columnList = "status, submitted_at"),
        @Index(name = "idx_content_reports_target", columnList = "target_type, target_id")
})
@Getter
@Setter
public class ContentReport {
    @Id
    private String id;

    @Column(name = "reporter_id", nullable = false)
    private String reporterId;

    @Column(name = "target_type", nullable = false, length = 20)
    private String targetType;

    @Column(name = "target_id", nullable = false)
    private String targetId;

    @Column(nullable = false, length = 40)
    private String category;

    @Column(columnDefinition = "TEXT")
    private String details;

    @Column(nullable = false, length = 20)
    private String status = "pending";

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt = Instant.now();

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "resolution_note", columnDefinition = "TEXT")
    private String resolutionNote;
}
