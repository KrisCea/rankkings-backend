package cl.rankkings.catalog_service.dto;

import cl.rankkings.catalog_service.model.RankableItem;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Email;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public class CatalogDtos {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RankableItemDto(
            String id,
            String category,
            String title,
            String description,
            RankableItem.CreatorEmbed creator,
            String uploadedBy,
            Integer year,
            String coverUrl,
            Map<String, String> identifiers,
            Map<String, String> details,
            String verificationStatus,
            String moderationStatus,
            String postId,
            double averageRating,
            int ratingsCount,
            String parentId,
            Integer position,
            int childrenCount,
            Double childrenAverageRating,
            boolean savedByCurrentUser,
            int savesCount,
            List<RankableItem.ExternalLinkEmbed> externalLinks,
            String createdAt,
            String ownershipStatus,
            boolean monetizationEligible
    ) {}

    public record OwnershipClaimInput(
            @NotBlank String ownershipType,
            @NotBlank @Email @Size(max = 254) String contactEmail,
            @Size(max = 2048) String officialLink,
            @NotBlank @Size(max = 2000) String explanation
    ) {}

    public record OwnershipClaimDto(
            String id,
            String itemId,
            String itemTitle,
            String itemCategory,
            String claimantId,
            String ownershipType,
            String contactEmail,
            String officialLink,
            String explanation,
            String status,
            String requestedAt,
            String reviewReason
    ) {}

    public record OwnershipClaimDecisionInput(
            @NotBlank @Size(max = 1000) String reason
    ) {}

    public record SavedItemDto(
            RankableItemDto item,
            String savedAt
    ) {}

    public record CreateRankableItemInput(
            @NotBlank @Size(max = 40) String category,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 5000) String description,
            @NotNull @Valid CreatorInput creator,
            Integer year,
            @Size(max = 2048) String coverUrl,
            Map<String, String> identifiers,
            Map<String, String> details,
            List<@Valid ExternalLinkInput> externalLinks,
            @NotBlank String uploadedBy,
            boolean uploaderVerified,
            @NotBlank String postId,
            String ownershipType,
            @Email @Size(max = 254) String contactEmail,
            @Size(max = 2048) String officialLink,
            @Size(max = 2000) String ownershipExplanation
    ) {
        public CreateRankableItemInput(
                String category,
                String title,
                String description,
                CreatorInput creator,
                Integer year,
                String coverUrl,
                Map<String, String> identifiers,
                Map<String, String> details,
                List<ExternalLinkInput> externalLinks,
                String uploadedBy,
                boolean uploaderVerified,
                String postId
        ) {
            this(category, title, description, creator, year, coverUrl, identifiers, details,
                    externalLinks, uploadedBy, uploaderVerified, postId, null, null, null, null);
        }
    }

    public record CreatorInput(
            @Size(max = 100) String id,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 2048) String avatarUrl,
            String linkedUserId,
            String linkedUsername
    ) {}

    public record ExternalLinkInput(
            @NotBlank @Size(max = 100) String label,
            @NotBlank @Size(max = 2048) String url,
            @NotBlank @Size(max = 20) String type
    ) {}

    public record RatingStatsUpdateInput(
            double averageRating,
            int ratingsCount
    ) {}

    public record ItemCoverUpdateInput(
            @NotBlank String postId,
            @NotNull @Size(max = 2048) String coverUrl
    ) {}

    public record ItemModerationUpdateInput(
            @NotBlank String postId,
            @NotBlank String status,
            @NotBlank String moderatedBy,
            @NotNull Instant moderatedAt,
            String reason
    ) {}
}
