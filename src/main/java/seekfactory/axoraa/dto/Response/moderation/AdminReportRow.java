package seekfactory.axoraa.dto.Response.moderation;

import java.time.Instant;

/**
 * Admin report queue row. {@code targetPreview} is a snapshot taken when the report was made;
 * {@code targetAvailable} says whether the content is still up now.
 */
public record AdminReportRow(
        String id, String targetType, String targetId, String targetPreview, boolean targetAvailable,
        String reason, String details,
        String reporterId, String reporterName, String reporterEmail,
        String reportedUserId, String reportedUserName,
        String status, String adminNote, String action,
        Instant createdAt, Instant reviewedAt, String reviewedBy) {}