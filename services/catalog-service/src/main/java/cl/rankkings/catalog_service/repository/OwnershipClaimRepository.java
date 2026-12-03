package cl.rankkings.catalog_service.repository;

import cl.rankkings.catalog_service.model.OwnershipClaim;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OwnershipClaimRepository extends JpaRepository<OwnershipClaim, String> {
    List<OwnershipClaim> findByStatusInOrderByRequestedAtAsc(List<String> statuses);

    List<OwnershipClaim> findByClaimantIdOrderByRequestedAtDesc(String claimantId);

    List<OwnershipClaim> findByItemIdAndStatusIn(String itemId, List<String> statuses);

    boolean existsByItemIdAndClaimantIdAndStatusIn(String itemId, String claimantId, List<String> statuses);

    void deleteByItemId(String itemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT claim FROM OwnershipClaim claim WHERE claim.id = :id")
    Optional<OwnershipClaim> findByIdForUpdate(@Param("id") String id);
}
