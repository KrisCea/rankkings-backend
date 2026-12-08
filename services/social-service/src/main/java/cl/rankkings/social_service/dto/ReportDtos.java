package cl.rankkings.social_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class ReportDtos {
    private ReportDtos() {}

    public record CreateReportInput(
            @NotBlank @Pattern(regexp = "spam|harassment|hate|impersonation|copyright|inappropriate|other")
            String category,
            @Size(max = 2000) String details
    ) {}

    public record ReviewReportInput(
            @NotBlank @Pattern(regexp = "reviewed|dismissed") String decision,
            @NotBlank @Size(max = 1000) String note
    ) {}

    public record ReportQueueItem(
            String id,
            String targetType,
            String targetId,
            String targetPostId,
            String targetLabel,
            String targetUsername,
            String targetAuthorUsername,
            String category,
            String details,
            String status,
            String submittedAt,
            String reporterUsername,
            String reviewedAt,
            String reviewerUsername,
            String resolutionNote
    ) {}
}
