package cl.rankkings.catalog_service.service;

import cl.rankkings.catalog_service.client.IdentityServiceClient;
import cl.rankkings.catalog_service.dto.CatalogDtos.RankableItemDto;
import cl.rankkings.catalog_service.dto.CatalogDtos.CreateRankableItemInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.OwnershipClaimDto;
import cl.rankkings.catalog_service.dto.CatalogDtos.OwnershipClaimInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.RatingStatsUpdateInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.ItemCoverUpdateInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.ItemModerationUpdateInput;
import cl.rankkings.catalog_service.dto.CatalogDtos.SavedItemDto;
import cl.rankkings.catalog_service.model.RankableItem;
import cl.rankkings.catalog_service.model.OwnershipClaim;
import cl.rankkings.catalog_service.model.SavedItem;
import cl.rankkings.catalog_service.repository.ItemRepository;
import cl.rankkings.catalog_service.repository.OwnershipClaimRepository;
import cl.rankkings.catalog_service.repository.SavedItemRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CatalogService {

    private final ItemRepository itemRepository;
    private final SavedItemRepository savedItemRepository;
    private final OwnershipClaimRepository ownershipClaims;
    private final IdentityServiceClient identityClient;

    @Transactional
    public RankableItemDto createItem(CreateRankableItemInput input) {
        validateOwnershipDeclaration(input.ownershipType(), input.contactEmail(),
                input.officialLink(), input.ownershipExplanation());
        validateCategoryDetails(input.category(), input.details());
        boolean verifiedCreatorClaim = input.uploaderVerified() && "creator".equals(input.ownershipType());
        RankableItem.CreatorEmbed creator = new RankableItem.CreatorEmbed(
                input.creator().id() == null || input.creator().id().isBlank()
                        ? UUID.randomUUID().toString()
                        : input.creator().id(),
                input.creator().name().trim(),
                input.creator().avatarUrl(),
                input.creator().linkedUserId(),
                input.creator().linkedUsername()
        );
        List<RankableItem.ExternalLinkEmbed> externalLinks = input.externalLinks() == null
                ? List.of()
                : input.externalLinks().stream()
                        .map(link -> new RankableItem.ExternalLinkEmbed(
                                UUID.randomUUID().toString(), link.label(), link.url(), link.type()))
                        .toList();

        RankableItem item = RankableItem.builder()
                .id(UUID.randomUUID().toString())
                .category(input.category())
                .title(input.title().trim())
                .description(input.description())
                .creator(creator)
                .uploadedBy(input.uploadedBy())
                .year(input.year())
                .coverUrl(input.coverUrl() == null ? "" : input.coverUrl())
                .identifiers(input.identifiers() == null ? Map.of() : input.identifiers())
                .details(input.details() == null ? Map.of() : input.details())
                .verificationStatus(input.uploaderVerified() ? "verified" : "unverified")
                .moderationStatus(input.uploaderVerified() ? "approved" : "pending")
                .ownershipStatus(input.ownershipType() == null
                        ? "unclaimed"
                        : verifiedCreatorClaim ? "approved" : "pending")
                .monetizationOwnerId(verifiedCreatorClaim ? input.uploadedBy() : null)
                .postId(input.postId())
                .externalLinks(externalLinks)
                .build();
        RankableItem saved = itemRepository.save(item);
        if (input.ownershipType() != null) {
            OwnershipClaim claim = newClaim(saved.getId(), input.ownershipType(), input.contactEmail(),
                    input.officialLink(), input.ownershipExplanation(), input.uploadedBy());
            if (verifiedCreatorClaim) {
                approveAutomatically(claim);
            }
            ownershipClaims.save(claim);
        }
        return toDto(saved, false);
    }

    @Transactional
    public OwnershipClaimDto submitOwnershipClaim(String itemId, OwnershipClaimInput input, String claimantId) {
        requireUser(claimantId);
        validateOwnershipDeclaration(input.ownershipType(), input.contactEmail(),
                input.officialLink(), input.explanation());
        RankableItem item = itemRepository.findByIdForUpdate(itemId)
                .orElseThrow(() -> new EntityNotFoundException("Obra no encontrada: " + itemId));
        if (!"approved".equals(item.getModerationStatus())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Obra no encontrada");
        }
        List<String> openStatuses = List.of("pending", "approved");
        if (ownershipClaims.existsByItemIdAndClaimantIdAndStatusIn(itemId, claimantId, openStatuses)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una solicitud activa para esta cuenta");
        }

        boolean verifiedUploaderSelfClaim = "creator".equals(input.ownershipType())
                && claimantId.equals(item.getUploadedBy())
                && identityClient.isVerified(claimantId)
                && item.getMonetizationOwnerId() == null
                && ("unclaimed".equals(item.getOwnershipStatus()) || "rejected".equals(item.getOwnershipStatus()));
        OwnershipClaim claim = newClaim(
                itemId, input.ownershipType(), input.contactEmail(), input.officialLink(), input.explanation(), claimantId);
        if (verifiedUploaderSelfClaim) {
            approveAutomatically(claim);
            item.setOwnershipStatus("approved");
            item.setMonetizationOwnerId(claimantId);
        } else if ("approved".equals(item.getOwnershipStatus()) || "pending".equals(item.getOwnershipStatus())
                || "disputed".equals(item.getOwnershipStatus())) {
            item.setOwnershipStatus("disputed");
        } else {
            item.setOwnershipStatus("pending");
        }
        ownershipClaims.save(claim);
        itemRepository.save(item);
        return toClaimDto(claim);
    }

    @Transactional(readOnly = true)
    public List<OwnershipClaimDto> pendingOwnershipClaims(String viewerRole) {
        requireAdmin(viewerRole);
        return ownershipClaims.findByStatusInOrderByRequestedAtAsc(List.of("pending")).stream()
                .map(this::toClaimDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OwnershipClaimDto> myOwnershipClaims(String claimantId) {
        requireUser(claimantId);
        return ownershipClaims.findByClaimantIdOrderByRequestedAtDesc(claimantId).stream()
                .map(this::toClaimDto)
                .toList();
    }

    @Transactional
    public OwnershipClaimDto approveOwnershipClaim(String claimId, String viewerId, String viewerRole) {
        requireAdmin(viewerRole);
        requireUser(viewerId);
        OwnershipClaim pendingClaim = ownershipClaims.findById(claimId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no encontrada"));
        RankableItem item = itemRepository.findByIdForUpdate(pendingClaim.getItemId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Obra no encontrada"));
        OwnershipClaim claim = ownershipClaims.findByIdForUpdate(claimId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no encontrada"));
        requirePendingClaim(claim);
        if (!identityClient.isVerified(claim.getClaimantId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cuenta titular debe estar verificada para habilitar monetización");
        }

        Instant reviewedAt = Instant.now();
        for (OwnershipClaim other : ownershipClaims.findByItemIdAndStatusIn(item.getId(), List.of("pending", "approved"))) {
            if (other.getId().equals(claimId)) continue;
            other.setStatus("superseded");
            other.setReviewedAt(reviewedAt);
            other.setReviewedBy(viewerId);
            other.setReviewReason("Titularidad asignada a otra solicitud.");
            ownershipClaims.save(other);
        }
        claim.setStatus("approved");
        claim.setReviewedAt(reviewedAt);
        claim.setReviewedBy(viewerId);
        claim.setReviewReason(null);
        ownershipClaims.save(claim);
        item.setMonetizationOwnerId(claim.getClaimantId());
        item.setOwnershipStatus("approved");
        itemRepository.save(item);
        return toClaimDto(claim);
    }

    @Transactional
    public OwnershipClaimDto rejectOwnershipClaim(
            String claimId, String reason, String viewerId, String viewerRole
    ) {
        requireAdmin(viewerRole);
        requireUser(viewerId);
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica el motivo del rechazo");
        }
        OwnershipClaim pendingClaim = ownershipClaims.findById(claimId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no encontrada"));
        RankableItem item = itemRepository.findByIdForUpdate(pendingClaim.getItemId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Obra no encontrada"));
        OwnershipClaim claim = ownershipClaims.findByIdForUpdate(claimId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no encontrada"));
        requirePendingClaim(claim);

        claim.setStatus("rejected");
        claim.setReviewedAt(Instant.now());
        claim.setReviewedBy(viewerId);
        claim.setReviewReason(reason.trim());
        ownershipClaims.save(claim);

        boolean anotherPending = !ownershipClaims.findByItemIdAndStatusIn(item.getId(), List.of("pending")).isEmpty();
        if (anotherPending) {
            item.setOwnershipStatus("disputed");
        } else if (item.getMonetizationOwnerId() != null) {
            item.setOwnershipStatus("approved");
        } else {
            item.setOwnershipStatus("rejected");
        }
        itemRepository.save(item);
        return toClaimDto(claim);
    }

    @Transactional(readOnly = true)
    public RankableItemDto getItemById(String itemId, String currentUserId) {
        return getItemById(itemId, currentUserId, null);
    }

    @Transactional(readOnly = true)
    public RankableItemDto getItemById(String itemId, String currentUserId, String currentUserRole) {
        RankableItem item = findEntityOrThrow(itemId);
        requireVisible(item, currentUserId, currentUserRole);
        boolean saved = currentUserId != null && savedItemRepository.existsByUserIdAndItemId(currentUserId, itemId);
        return toDto(item, saved);
    }

    @Transactional(readOnly = true)
    public RankableItemDto getItemInternal(String itemId) {
        return toDto(findEntityOrThrow(itemId), false);
    }

    @Transactional(readOnly = true)
    public List<RankableItemDto> getItemsForModeration(String status) {
        return itemRepository.findByModerationStatusOrderByCreatedAtDesc(status).stream()
                .map(item -> toDto(item, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RankableItemDto> searchItems(String query, String currentUserId) {
        return searchItems(query, currentUserId, null);
    }

    @Transactional(readOnly = true)
    public List<RankableItemDto> searchItems(String query, String currentUserId, String currentUserRole) {
        List<RankableItem> items = itemRepository.findAllByTitleContainingIgnoreCaseOrderByTitleAsc(
                query == null ? "" : query.trim());
        items = items.stream()
                .filter(item -> canView(item, currentUserId, currentUserRole))
                .toList();
        if (items.isEmpty()) {
            return List.of();
        }

        Set<String> savedIds = currentUserId == null
                ? Set.of()
                : savedItemRepository.findSavedItemIdsByUser(
                        currentUserId, items.stream().map(RankableItem::getId).toList());

        return items.stream()
                .map(item -> toDto(item, savedIds.contains(item.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RankableItemDto> getChildren(String parentId, String currentUserId) {
        return getChildren(parentId, currentUserId, null);
    }

    @Transactional(readOnly = true)
    public List<RankableItemDto> getChildren(String parentId, String currentUserId, String currentUserRole) {
        if (!itemRepository.existsById(parentId)) {
            throw new EntityNotFoundException("Obra padre no encontrada: " + parentId);
        }

        RankableItem parent = findEntityOrThrow(parentId);
        requireVisible(parent, currentUserId, currentUserRole);
        List<RankableItem> children = itemRepository.findByParentIdOrderByPositionAsc(parentId).stream()
                .filter(item -> canView(item, currentUserId, currentUserRole))
                .toList();
        if (children.isEmpty()) {
            return List.of();
        }

        Set<String> savedIds = (currentUserId == null)
                ? Set.of()
                : savedItemRepository.findSavedItemIdsByUser(currentUserId, children.stream().map(RankableItem::getId).toList());

        return children.stream()
                .map(child -> toDto(child, savedIds.contains(child.getId())))
                .toList();
    }

    @Transactional
    public RankableItemDto saveItem(String itemId, String userId) {
        RankableItem item = findEntityOrThrow(itemId);
        if (!"approved".equals(item.getModerationStatus())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Obra no encontrada");
        }
        if (!savedItemRepository.existsByUserIdAndItemId(userId, itemId)) {
            savedItemRepository.save(SavedItem.builder()
                    .userId(userId)
                    .itemId(itemId)
                    .build());
            item.setSavesCount(savedItemRepository.countByItemId(itemId));
            itemRepository.save(item);
        }
        return toDto(item, true);
    }

    @Transactional
    public RankableItemDto unsaveItem(String itemId, String userId) {
        RankableItem item = findEntityOrThrow(itemId);
        savedItemRepository.findByUserIdAndItemId(userId, itemId).ifPresent(existing -> {
            savedItemRepository.delete(existing);
            item.setSavesCount(savedItemRepository.countByItemId(itemId));
            itemRepository.save(item);
        });
        return toDto(item, false);
    }

    @Transactional(readOnly = true)
    public List<SavedItemDto> getSavedItemsByUser(String userId) {
        List<SavedItem> savedList = savedItemRepository.findByUserIdOrderBySavedAtDesc(userId);
        if (savedList.isEmpty()) {
            return List.of();
        }

        List<String> itemIds = savedList.stream().map(SavedItem::getItemId).toList();
        Map<String, RankableItem> itemsMap = itemRepository.findAllById(itemIds).stream()
                .collect(Collectors.toMap(RankableItem::getId, Function.identity()));

        return savedList.stream()
                .filter(saved -> itemsMap.containsKey(saved.getItemId()))
                .filter(saved -> canView(itemsMap.get(saved.getItemId()), userId, null))
                .map(saved -> new SavedItemDto(
                        toDto(itemsMap.get(saved.getItemId()), true),
                        saved.getSavedAt().toString()
                ))
                .toList();
    }

    @Transactional
    public void updateItemRatingStats(String itemId, RatingStatsUpdateInput input) {
        RankableItem item = findEntityOrThrow(itemId);
        item.setAverageRating(input.averageRating());
        item.setRatingsCount(input.ratingsCount());
        itemRepository.save(item);

        if (item.getParentId() != null) {
            itemRepository.findById(item.getParentId()).ifPresent(parent -> {
                Double childrenAvg = itemRepository.calculateChildrenAverageRating(parent.getId());
                parent.setChildrenAverageRating(childrenAvg != null ? Math.round(childrenAvg * 10.0) / 10.0 : null);
                itemRepository.save(parent);
            });
        }
    }

    @Transactional
    public void updateItemCover(String itemId, ItemCoverUpdateInput input) {
        RankableItem item = findEntityOrThrow(itemId);
        if (!item.getPostId().equals(input.postId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La obra no pertenece a esta publicación");
        }
        item.setCoverUrl(input.coverUrl());
        itemRepository.save(item);
    }

    @Transactional
    public void updateItemModerationStatus(String itemId, ItemModerationUpdateInput input) {
        RankableItem item = itemRepository.findByIdForUpdate(itemId)
                .orElseThrow(() -> new EntityNotFoundException("Obra no encontrada: " + itemId));
        if (!item.getPostId().equals(input.postId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La obra no pertenece a esta publicación");
        }
        if (!List.of("pending", "approved", "rejected").contains(input.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado de moderación inválido");
        }
        if (!"pending".equals(item.getModerationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El Rankable Item ya fue moderado");
        }
        item.setModerationStatus(input.status());
        item.setVerificationStatus("approved".equals(input.status()) ? "verified" : "unverified");
        item.setModeratedBy(input.moderatedBy());
        item.setModeratedAt(input.moderatedAt());
        item.setModerationReason(input.reason());
        itemRepository.save(item);
    }

    @Transactional
    public void deleteCreatedItemByPostId(String postId) {
        itemRepository.findFirstByPostId(postId).ifPresent(item -> {
            ownershipClaims.deleteByItemId(item.getId());
            savedItemRepository.deleteByItemId(item.getId());
            itemRepository.delete(item);
        });
    }

    private RankableItem findEntityOrThrow(String itemId) {
        return itemRepository.findById(itemId)
                .orElseThrow(() -> new EntityNotFoundException("Obra no encontrada: " + itemId));
    }

    private void requireVisible(RankableItem item, String currentUserId, String currentUserRole) {
        if (!canView(item, currentUserId, currentUserRole)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Obra no encontrada");
        }
    }

    private boolean canView(RankableItem item, String currentUserId, String currentUserRole) {
        return "approved".equals(item.getModerationStatus())
                || "admin".equals(currentUserRole)
                || "moderator".equals(currentUserRole)
                || (currentUserId != null && currentUserId.equals(item.getUploadedBy()));
    }

    private RankableItemDto toDto(RankableItem entity, boolean savedByCurrentUser) {
        return new RankableItemDto(
                entity.getId(),
                entity.getCategory(),
                entity.getTitle(),
                entity.getDescription(),
                entity.getCreator(),
                entity.getUploadedBy(),
                entity.getYear(),
                entity.getCoverUrl(),
                entity.getIdentifiers(),
                entity.getDetails() == null ? Map.of() : entity.getDetails(),
                entity.getVerificationStatus(),
                entity.getModerationStatus(),
                entity.getPostId(),
                entity.getAverageRating(),
                entity.getRatingsCount(),
                entity.getParentId(),
                entity.getPosition(),
                entity.getChildrenCount(),
                entity.getChildrenAverageRating(),
                savedByCurrentUser,
                entity.getSavesCount(),
                entity.getExternalLinks(),
                entity.getCreatedAt().toString(),
                entity.getOwnershipStatus(),
                "approved".equals(entity.getOwnershipStatus())
                        && "approved".equals(entity.getModerationStatus())
                        && entity.getMonetizationOwnerId() != null
        );
    }

    private OwnershipClaim newClaim(
            String itemId,
            String ownershipType,
            String contactEmail,
            String officialLink,
            String explanation,
            String claimantId
    ) {
        OwnershipClaim claim = new OwnershipClaim();
        claim.setId(UUID.randomUUID().toString());
        claim.setItemId(itemId);
        claim.setClaimantId(claimantId);
        claim.setOwnershipType(ownershipType);
        claim.setContactEmail(contactEmail.trim());
        claim.setOfficialLink(officialLink == null || officialLink.isBlank() ? null : requireHttpsLink(officialLink));
        claim.setExplanation(explanation.trim());
        claim.setStatus("pending");
        claim.setRequestedAt(Instant.now());
        return claim;
    }

    private void approveAutomatically(OwnershipClaim claim) {
        claim.setStatus("approved");
        claim.setReviewedAt(Instant.now());
        claim.setReviewedBy("system:verified-uploader");
    }

    private OwnershipClaimDto toClaimDto(OwnershipClaim claim) {
        RankableItem item = findEntityOrThrow(claim.getItemId());
        return new OwnershipClaimDto(
                claim.getId(),
                item.getId(),
                item.getTitle(),
                item.getCategory(),
                claim.getClaimantId(),
                claim.getOwnershipType(),
                claim.getContactEmail(),
                claim.getOfficialLink(),
                claim.getExplanation(),
                claim.getStatus(),
                claim.getRequestedAt().toString(),
                claim.getReviewReason()
        );
    }

    private void validateOwnershipDeclaration(
            String ownershipType,
            String contactEmail,
            String officialLink,
            String explanation
    ) {
        if (ownershipType == null) {
            if ((contactEmail != null && !contactEmail.isBlank())
                    || (officialLink != null && !officialLink.isBlank())
                    || (explanation != null && !explanation.isBlank())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Selecciona la relación de titularidad antes de enviar evidencia");
            }
            return;
        }
        if (!List.of("creator", "representative").contains(ownershipType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de titularidad inválido");
        }
        if (contactEmail == null || contactEmail.isBlank()
                || explanation == null || explanation.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Indica un correo de contacto y explica tu relación con la obra");
        }
        if (officialLink != null && !officialLink.isBlank()) requireHttpsLink(officialLink);
    }

    private String requireHttpsLink(String value) {
        try {
            URI uri = URI.create(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IllegalArgumentException();
            }
            return uri.toString();
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El enlace oficial debe ser HTTPS");
        }
    }

    private void requireUser(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Inicia sesión");
        }
    }

    private void requireAdmin(String viewerRole) {
        if (!"admin".equals(viewerRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere rol admin");
        }
    }

    private void requirePendingClaim(OwnershipClaim claim) {
        if (!"pending".equals(claim.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud ya fue revisada");
        }
    }

    private void validateCategoryDetails(String category, Map<String, String> details) {
        Map<String, List<String>> requiredFields = Map.of(
                "music", List.of("format"),
                "podcasts", List.of("format"),
                "books", List.of("format"),
                "movies", List.of("format"),
                "series", List.of("format"),
                "concerts", List.of("eventDate", "venue", "city"),
                "videogames", List.of("platform"),
                "art", List.of("medium"),
                "boardgames", List.of("minPlayers", "maxPlayers", "playingTimeMinutes")
        );
        List<String> required = requiredFields.get(category);
        if (required == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "category inválida");
        }
        if (details == null || details.isEmpty()) {
            return;
        }
        Map<String, String> supplied = details == null ? Map.of() : details;
        List<String> missing = required.stream()
                .filter(field -> supplied.get(field) == null || supplied.get(field).isBlank())
                .toList();
        if (!missing.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Faltan datos para " + category + ": " + String.join(", ", missing));
        }
    }
}
