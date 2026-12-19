package seekfactory.axoraa.services.serviceImpl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import seekfactory.axoraa.dto.Request.moderation.ReportCreateRequest;
import seekfactory.axoraa.dto.Request.moderation.ReportDecisionRequest;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.Page;
import seekfactory.axoraa.dto.Response.moderation.AdminReportRow;
import seekfactory.axoraa.dto.Response.moderation.ReportCreatedResponse;
import seekfactory.axoraa.entity.Comments.Comment;
import seekfactory.axoraa.entity.ContentReport;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.entity.Messages.Conversation;
import seekfactory.axoraa.entity.Messages.Message;
import seekfactory.axoraa.entity.Product;
import seekfactory.axoraa.entity.Reels.Reel;
import seekfactory.axoraa.entity.User;
import seekfactory.axoraa.enums.ReportAction;
import seekfactory.axoraa.enums.ReportReason;
import seekfactory.axoraa.enums.ReportStatus;
import seekfactory.axoraa.enums.ReportTargetType;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ForbiddenException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.Comments.CommentRepository;
import seekfactory.axoraa.repository.ContentReportRepository;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.Messages.MessageRepository;
import seekfactory.axoraa.repository.ProductRepository;
import seekfactory.axoraa.repository.Reels.ReelRepository;
import seekfactory.axoraa.repository.UserRepository;
import seekfactory.axoraa.services.services.CommentService;
import seekfactory.axoraa.services.services.ConversationService;

import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Users report objectionable content or accounts; admins review the reports and may take the content
 * down (App Store guideline 1.2 / Google Play UGC policy). Reporting never exposes anything to the
 * reporter: a message can only be reported by a participant of its conversation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ReportService {

    private static final int MAX_PAGE_SIZE = 100;
    static final int PREVIEW_LENGTH = 300;
    static final String SELF_REPORT = "You can't report your own content.";

    /** Emails admins about new reports (optional: absent in unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private seekfactory.axoraa.services.AdminAlertService adminAlerts;

    private final ContentReportRepository reportRepository;
    private final UserRepository userRepository;
    private final ReelRepository reelRepository;
    private final ProductRepository productRepository;
    private final CommentRepository commentRepository;
    private final MessageRepository messageRepository;
    private final ManufacturerRepository manufacturerRepository;
    private final CommentService commentService;
    private final ConversationService conversationService;

    /** The report and whether it was just created (false: an identical open report already existed). */
    public record Filed(ReportCreatedResponse report, boolean created) {}

    /** Who is responsible for a target, and a short snapshot of it. */
    private record Target(User owner, String preview) {}

    public Filed create(String reporterId, ReportCreateRequest request) {
        ReportTargetType type = parse(ReportTargetType.class, request.getTargetType(), "targetType");
        ReportReason reason = parse(ReportReason.class, request.getReason(), "reason");
        String targetId = request.getTargetId() == null ? "" : request.getTargetId().trim();
        if (targetId.isEmpty()) throw new BadRequestException("targetId is required");
        String details = blankToNull(request.getDetails());
        if (details != null && details.length() > 1000) {
            throw new BadRequestException("Details must be at most 1000 characters");
        }

        Target target = resolve(type, targetId, reporterId);
        if (target.owner() != null && reporterId.equals(target.owner().getId())) {
            throw new BadRequestException(SELF_REPORT);
        }
        // Serializes this user's reports so a double tap cannot file the same one twice
        User reporter = userRepository.findForUpdate(reporterId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", reporterId));
        var existing = reportRepository.findFirstByReporterIdAndTargetTypeAndTargetIdAndStatus(
                reporterId, type, targetId, ReportStatus.OPEN);
        if (existing.isPresent()) {
            return new Filed(new ReportCreatedResponse(existing.get().getId(), existing.get().getStatus().name()), false);
        }
        ContentReport saved = reportRepository.save(ContentReport.builder()
                .reporter(reporter)
                .targetType(type)
                .targetId(targetId)
                .reportedUser(target.owner())
                .targetPreview(preview(target.preview()))
                .reason(reason)
                .details(details)
                .build());
        log.info("Report {} by user {}: {} {} ({})", saved.getId(), reporterId, type, targetId, reason);
        if (adminAlerts != null) {
            adminAlerts.newReport(type.name(), reason.name(), saved.getTargetPreview(), reporter.getName(),
                    target.owner() != null ? target.owner().getName() : null);
        }
        return new Filed(new ReportCreatedResponse(saved.getId(), saved.getStatus().name()), true);
    }

    private Target resolve(ReportTargetType type, String id, String reporterId) {
        return switch (type) {
            case SEEK -> {
                Reel reel = reelRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Seek", "id", id));
                yield new Target(ownerOf(reel.getManufacturer()), reel.getTitle());
            }
            case PRODUCT -> {
                Product product = productRepository.findById(id)
                        .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                        .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
                yield new Target(ownerOf(product.getManufacturer()), product.getName());
            }
            case COMMENT -> {
                Comment comment = commentRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Comment", "id", id));
                yield new Target(comment.getUser(), comment.getContent());
            }
            case MESSAGE -> {
                Message message = messageRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Message", "id", id));
                Conversation c = message.getConversation();
                boolean participant = c.getBuyer().getId().equals(reporterId)
                        || (c.getManufacturer().getUser() != null
                        && c.getManufacturer().getUser().getId().equals(reporterId));
                if (!participant) throw new ForbiddenException("You can only report messages in your own conversations");
                String text = message.getDeletedAt() != null ? "(deleted message)"
                        : !message.getMessageText().isBlank() ? message.getMessageText()
                        : message.getAttachmentName() != null ? "Attachment: " + message.getAttachmentName() : "";
                yield new Target(message.getSender(), text);
            }
            case MANUFACTURER -> {
                Manufacturer m = manufacturerRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Manufacturer", "id", id));
                yield new Target(m.getUser(), m.getName());
            }
            case USER -> {
                User user = userRepository.findById(id)
                        .filter(u -> u.getDeletedAt() == null)
                        .orElseThrow(() -> new ResourceNotFoundException("User", "id", id));
                yield new Target(user, user.getName());
            }
        };
    }

    private static User ownerOf(Manufacturer m) {
        return m != null ? m.getUser() : null;
    }

    /* ───────────────────────────── Admin ───────────────────────────── */

    @Transactional(readOnly = true)
    public Page<AdminReportRow> list(String status, String type, String q, int page, int size) {
        Set<ReportStatus> statuses = isAll(status) ? EnumSet.allOf(ReportStatus.class)
                : EnumSet.of(parse(ReportStatus.class, status, "status"));
        Set<ReportTargetType> types = isAll(type) ? EnumSet.allOf(ReportTargetType.class)
                : EnumSet.of(parse(ReportTargetType.class, type, "type"));
        String query = q == null ? "" : q.trim();
        if (query.length() > 200) query = query.substring(0, 200);
        String pattern = "%" + query.toLowerCase(Locale.ROOT) + "%";
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        var result = reportRepository.search(statuses, types, pattern, query,
                PageRequest.of(Math.max(page, 0), safeSize));
        List<AdminReportRow> rows = result.getContent().stream().map(this::toRow).toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        long all = 0;
        for (ReportStatus s : ReportStatus.values()) {
            long n = reportRepository.countByStatus(s);
            counts.put(s.name(), n);
            all += n;
        }
        counts.put("all_count", all);
        return new Page<>(rows, result.getTotalElements(), result.getNumber(), safeSize, counts);
    }

    /**
     * Resolves or dismisses an open report. {@code removeContent} (RESOLVED only) takes the content
     * down; resolving also resolves the other open reports on the same target.
     */
    public AdminReportRow decide(String reportId, ReportDecisionRequest decision, String adminId) {
        ReportStatus status = parse(ReportStatus.class, decision.getStatus(), "status");
        if (status == ReportStatus.OPEN) throw new BadRequestException("status must be RESOLVED or DISMISSED");
        boolean remove = Boolean.TRUE.equals(decision.getRemoveContent());
        if (remove && status != ReportStatus.RESOLVED) {
            throw new BadRequestException("Content can only be removed when resolving a report");
        }
        ContentReport report = reportRepository.findByIdForUpdate(reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Report", "id", reportId));
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new BadRequestException("This report was already " + report.getStatus().name().toLowerCase(Locale.ROOT));
        }
        ReportAction action = remove && removeContent(report.getTargetType(), report.getTargetId())
                ? ReportAction.CONTENT_REMOVED : ReportAction.NONE;
        String note = blankToNull(decision.getNote());
        close(report, status, action, note, adminId);
        if (status == ReportStatus.RESOLVED) {
            for (ContentReport other : reportRepository.findByTargetTypeAndTargetIdAndStatus(
                    report.getTargetType(), report.getTargetId(), ReportStatus.OPEN)) {
                if (!other.getId().equals(report.getId())) close(other, status, action, note, adminId);
            }
        }
        log.info("Admin {} {} report {} ({} {}), action {}", adminId, status, reportId, report.getTargetType(),
                report.getTargetId(), action);
        return toRow(report);
    }

    /** Takes the target down; true when there was content to take down. */
    private boolean removeContent(ReportTargetType type, String id) {
        return switch (type) {
            case COMMENT -> commentService.removeForModeration(id);
            case MESSAGE -> conversationService.removeMessageForModeration(id);
            case SEEK -> reelRepository.findById(id).map(reel -> {
                reel.setListed(false);
                reelRepository.save(reel);
                return true;
            }).orElse(false);
            case PRODUCT -> productRepository.findById(id).filter(p -> Boolean.TRUE.equals(p.getIsActive())).map(p -> {
                p.setListed(false);
                productRepository.save(p);
                return true;
            }).orElse(false);
            // Accounts are suspended from the Users screen, not here
            case MANUFACTURER, USER -> false;
        };
    }

    private void close(ContentReport report, ReportStatus status, ReportAction action, String note, String adminId) {
        report.setStatus(status);
        report.setAction(action);
        report.setAdminNote(note);
        report.setReviewedBy(adminId);
        report.setReviewedAt(Instant.now());
        reportRepository.save(report);
    }

    /** Whether the reported content is still up. */
    private boolean available(ReportTargetType type, String id) {
        return switch (type) {
            case SEEK -> reelRepository.findById(id).map(r -> !Boolean.FALSE.equals(r.getListed())).orElse(false);
            case PRODUCT -> productRepository.findById(id).map(Product::isPubliclyVisible).orElse(false);
            case COMMENT -> commentRepository.existsById(id);
            case MESSAGE -> messageRepository.findById(id).map(m -> m.getDeletedAt() == null).orElse(false);
            case MANUFACTURER -> manufacturerRepository.existsById(id);
            case USER -> userRepository.findById(id).map(u -> u.getDeletedAt() == null).orElse(false);
        };
    }

    private AdminReportRow toRow(ContentReport r) {
        User reporter = r.getReporter();
        User reported = r.getReportedUser();
        return new AdminReportRow(r.getId(), r.getTargetType().name(), r.getTargetId(), r.getTargetPreview(),
                available(r.getTargetType(), r.getTargetId()), r.getReason().name(), r.getDetails(),
                reporter.getId(), reporter.getName(), reporter.getEmail(),
                reported != null ? reported.getId() : null, reported != null ? reported.getName() : null,
                r.getStatus().name(), r.getAdminNote(), r.getAction().name(),
                r.getCreatedAt(), r.getReviewedAt(), r.getReviewedBy());
    }

    /* ───────────────────────────── Helpers ───────────────────────────── */

    private static boolean isAll(String value) {
        return value == null || value.isBlank() || "ALL".equalsIgnoreCase(value.trim());
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String field) {
        if (value == null || value.isBlank()) throw new BadRequestException(field + " is required");
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown " + field + ": " + value);
        }
    }

    static String preview(String text) {
        if (text == null) return null;
        String one = text.replaceAll("\\s+", " ").trim();
        return one.length() > PREVIEW_LENGTH ? one.substring(0, PREVIEW_LENGTH - 3) + "..." : one;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
