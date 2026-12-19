package seekfactory.axoraa.dto.Response.moderation;

/** Returned when a report is filed (or an identical open one already existed). */
public record ReportCreatedResponse(String id, String status) {}