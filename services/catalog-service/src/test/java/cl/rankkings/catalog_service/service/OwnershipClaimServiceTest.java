package cl.rankkings.catalog_service.service;

import cl.rankkings.catalog_service.client.IdentityServiceClient;
import cl.rankkings.catalog_service.model.OwnershipClaim;
import cl.rankkings.catalog_service.model.RankableItem;
import cl.rankkings.catalog_service.dto.CatalogDtos.CreateRankableItemInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.CreatorInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.OwnershipClaimInput;
import cl.rankkings.catalog_service.repository.ItemRepository;
import cl.rankkings.catalog_service.repository.OwnershipClaimRepository;
import cl.rankkings.catalog_service.repository.SavedItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OwnershipClaimServiceTest {
    @Mock private ItemRepository items;
    @Mock private SavedItemRepository savedItems;
    @Mock private OwnershipClaimRepository claims;
    @Mock private IdentityServiceClient identity;

    private CatalogService service;
    private RankableItem item;
    private OwnershipClaim claim;

    @BeforeEach
    void setUp() {
        service = new CatalogService(items, savedItems, claims, identity);
        item = RankableItem.builder()
                .id("item-1")
                .category("books")
                .title("Example book")
                .creator(new RankableItem.CreatorEmbed("creator-1", "Author", null, null, null))
                .uploadedBy("uploader-1")
                .moderationStatus("approved")
                .ownershipStatus("pending")
                .postId("post-1")
                .build();
        claim = new OwnershipClaim();
        claim.setId("claim-1");
        claim.setItemId(item.getId());
        claim.setClaimantId("claimant-1");
        claim.setOwnershipType("creator");
        claim.setContactEmail("owner@example.com");
        claim.setExplanation("I am the rights holder.");
        claim.setStatus("pending");
    }

    @Test
    void refusesToApproveOwnershipForAnUnverifiedAccount() {
        when(claims.findById(claim.getId())).thenReturn(Optional.of(claim));
        when(items.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));
        when(claims.findByIdForUpdate(claim.getId())).thenReturn(Optional.of(claim));
        when(identity.isVerified(claim.getClaimantId())).thenReturn(false);

        assertThrows(ResponseStatusException.class,
                () -> service.approveOwnershipClaim(claim.getId(), "admin-1", "admin"));
        assertEquals("pending", claim.getStatus());
        assertEquals("pending", item.getOwnershipStatus());
        assertFalse(serviceableEligibility());
    }

    @Test
    void approvedVerifiedClaimGetsItemAttribution() {
        when(claims.findById(claim.getId())).thenReturn(Optional.of(claim));
        when(items.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));
        when(claims.findByIdForUpdate(claim.getId())).thenReturn(Optional.of(claim));
        when(identity.isVerified(claim.getClaimantId())).thenReturn(true);
        when(claims.findByItemIdAndStatusIn(item.getId(), List.of("pending", "approved")))
                .thenReturn(List.of(claim));
        when(claims.save(any(OwnershipClaim.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.save(any(RankableItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.findById(item.getId())).thenReturn(Optional.of(item));

        service.approveOwnershipClaim(claim.getId(), "admin-1", "admin");
        var result = service.getItemInternal(item.getId());

        assertEquals("claimant-1", item.getMonetizationOwnerId());
        assertEquals("approved", item.getOwnershipStatus());
        assertTrue(result.monetizationEligible());
    }

    @Test
    void nonAdministratorsCannotReadClaimQueue() {
        assertThrows(ResponseStatusException.class, () -> service.pendingOwnershipClaims("user"));
    }

    @Test
    void competingClaimFreezesMonetizationUntilReview() {
        item.setOwnershipStatus("approved");
        item.setMonetizationOwnerId("current-owner");
        when(items.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));
        when(claims.existsByItemIdAndClaimantIdAndStatusIn(
                item.getId(), "claimant-1", List.of("pending", "approved"))).thenReturn(false);
        when(claims.save(any(OwnershipClaim.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.save(any(RankableItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.findById(item.getId())).thenReturn(Optional.of(item));

        service.submitOwnershipClaim(item.getId(), new OwnershipClaimInput(
                "creator", "owner@example.com", null, "I own this work."), "claimant-1");

        assertEquals("disputed", item.getOwnershipStatus());
        assertEquals("current-owner", item.getMonetizationOwnerId());
        assertFalse(service.getItemInternal(item.getId()).monetizationEligible());
    }

    @Test
    void verifiedUploaderOwnDeclarationIsApprovedAutomatically() {
        when(items.save(any(RankableItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(claims.save(any(OwnershipClaim.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.createItem(new CreateRankableItemInput(
                "books",
                "My book",
                null,
                new CreatorInput(null, "My name", null, null, null),
                null,
                null,
                java.util.Map.of(),
                java.util.Map.of(),
                List.of(),
                "verified-uploader",
                true,
                "post-2",
                "creator",
                "creator@example.com",
                null,
                "I created this work."
        ));

        assertEquals("approved", result.ownershipStatus());
        assertTrue(result.monetizationEligible());
        var savedItem = org.mockito.ArgumentCaptor.forClass(RankableItem.class);
        verify(items).save(savedItem.capture());
        assertEquals("verified-uploader", savedItem.getValue().getMonetizationOwnerId());
        var savedClaim = org.mockito.ArgumentCaptor.forClass(OwnershipClaim.class);
        verify(claims).save(savedClaim.capture());
        assertEquals("approved", savedClaim.getValue().getStatus());
        assertEquals("system:verified-uploader", savedClaim.getValue().getReviewedBy());
    }

    @Test
    void verifiedUploaderCanClaimOwnPreviouslyUnclaimedUploadAutomatically() {
        item.setOwnershipStatus("unclaimed");
        when(items.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));
        when(items.save(any(RankableItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.findById(item.getId())).thenReturn(Optional.of(item));
        when(claims.existsByItemIdAndClaimantIdAndStatusIn(
                item.getId(), "uploader-1", List.of("pending", "approved"))).thenReturn(false);
        when(claims.save(any(OwnershipClaim.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(identity.isVerified("uploader-1")).thenReturn(true);

        var result = service.submitOwnershipClaim(item.getId(), new OwnershipClaimInput(
                "creator", "owner@example.com", null, "I created this work."), "uploader-1");

        assertEquals("approved", result.status());
        assertEquals("approved", item.getOwnershipStatus());
        assertEquals("uploader-1", item.getMonetizationOwnerId());
        assertTrue(service.getItemInternal(item.getId()).monetizationEligible());
    }

    private boolean serviceableEligibility() {
        when(items.findById(item.getId())).thenReturn(Optional.of(item));
        return service.getItemInternal(item.getId()).monetizationEligible();
    }
}
