package cl.rankkings.social_service.repository;

import cl.rankkings.social_service.model.ContentReport;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ContentReportRepository extends JpaRepository<ContentReport, String> {
    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
            String reporterId, String targetType, String targetId, String status);

    Page<ContentReport> findByStatusOrderBySubmittedAtDesc(String status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select report from ContentReport report where report.id = :reportId")
    Optional<ContentReport> findByIdForUpdate(@Param("reportId") String reportId);
}
