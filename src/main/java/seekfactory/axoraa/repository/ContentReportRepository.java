package seekfactory.axoraa.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import seekfactory.axoraa.entity.ContentReport;
import seekfactory.axoraa.enums.ReportStatus;
import seekfactory.axoraa.enums.ReportTargetType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ContentReportRepository extends JpaRepository<ContentReport, String> {

    Optional<ContentReport> findFirstByReporterIdAndTargetTypeAndTargetIdAndStatus(
            String reporterId, ReportTargetType targetType, String targetId, ReportStatus status);

    List<ContentReport> findByTargetTypeAndTargetIdAndStatus(
            ReportTargetType targetType, String targetId, ReportStatus status);

    long countByStatus(ReportStatus status);

    /**
     * Admin queue: status and type filters, plus a case-insensitive search over the reporter's and the
     * reported user's name/email, the target preview and the details.
     */
    @EntityGraph(attributePaths = {"reporter", "reportedUser"})
    @Query(value = """
            SELECT r FROM ContentReport r JOIN r.reporter rp LEFT JOIN r.reportedUser ru
            WHERE r.status IN :statuses AND r.targetType IN :types
              AND (LOWER(COALESCE(rp.name, '')) LIKE :pattern OR LOWER(COALESCE(rp.email, '')) LIKE :pattern
                   OR LOWER(COALESCE(ru.name, '')) LIKE :pattern OR LOWER(COALESCE(ru.email, '')) LIKE :pattern
                   OR LOWER(COALESCE(r.targetPreview, '')) LIKE :pattern
                   OR LOWER(COALESCE(r.details, '')) LIKE :pattern
                   OR r.targetId = :exact OR r.id = :exact)
            ORDER BY r.createdAt DESC
            """, countQuery = """
            SELECT COUNT(r) FROM ContentReport r JOIN r.reporter rp LEFT JOIN r.reportedUser ru
            WHERE r.status IN :statuses AND r.targetType IN :types
              AND (LOWER(COALESCE(rp.name, '')) LIKE :pattern OR LOWER(COALESCE(rp.email, '')) LIKE :pattern
                   OR LOWER(COALESCE(ru.name, '')) LIKE :pattern OR LOWER(COALESCE(ru.email, '')) LIKE :pattern
                   OR LOWER(COALESCE(r.targetPreview, '')) LIKE :pattern
                   OR LOWER(COALESCE(r.details, '')) LIKE :pattern
                   OR r.targetId = :exact OR r.id = :exact)
            """)
    Page<ContentReport> search(@Param("statuses") Collection<ReportStatus> statuses,
                               @Param("types") Collection<ReportTargetType> types,
                               @Param("pattern") String pattern,
                               @Param("exact") String exact,
                               Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ContentReport r WHERE r.id = :id")
    Optional<ContentReport> findByIdForUpdate(@Param("id") String id);
}
