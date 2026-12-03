package cl.rankkings.catalog_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "ownership_claims", indexes = {
        @Index(name = "idx_ownership_claim_status", columnList = "status, requested_at"),
        @Index(name = "idx_ownership_claim_item", columnList = "item_id, status")
})
@Getter
@Setter
public class OwnershipClaim {
    @Id
    private String id;

    @Column(name = "item_id", nullable = false)
    private String itemId;

    @Column(name = "claimant_id", nullable = false)
    private String claimantId;

    @Column(name = "ownership_type", nullable = false, length = 20)
    private String ownershipType;

    @Column(name = "contact_email", nullable = false, length = 254)
    private String contactEmail;

    @Column(name = "official_link", length = 2048)
    private String officialLink;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Column(nullable = false, length = 20)
    private String status = "pending";

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;
}
