package seekfactory.axoraa.entity;

import jakarta.persistence.*;
import lombok.*;
import seekfactory.axoraa.enums.ReportAction;
import seekfactory.axoraa.enums.ReportReason;
import seekfactory.axoraa.enums.ReportStatus;
import seekfactory.axoraa.enums.ReportTargetType;

import java.time.Instant;

/**
 * A signed-in user reporting a seek, product, comment, message, factory or user as objectionable.
 * Reviewed by an admin, who may take the content down. {@code targetId} is deliberately not a
 * foreign key: the report outlives removed content, and {@code targetPreview} keeps a short snapshot.
 */
@Entity
@Table(name = "content_reports")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ContentReport extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 16)
    private ReportTargetType targetType;

    @Column(name = "target_id", nullable = false, length = 64)
    private String targetId;

    /** Author/owner of the target when it was reported; null when it has none (or was deleted). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_user_id")
    private User reportedUser;

    @Column(name = "target_preview", length = 300)
    private String targetPreview;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 16)
    private ReportReason reason;

    @Column(name = "details", length = 1000)
    private String details;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    @Builder.Default
    private ReportStatus status = ReportStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 16)
    @Builder.Default
    private ReportAction action = ReportAction.NONE;

    @Column(name = "admin_note", columnDefinition = "TEXT")
    private String adminNote;

    @Column(name = "reviewed_by", length = 64)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;
}
