package seekfactory.axoraa.dto.Request.moderation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A user reporting content or an account. Type and reason are strings so an unknown value gets a
 * clear 400 message (checked in ReportService).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportCreateRequest {

    /** SEEK, PRODUCT, COMMENT, MESSAGE, MANUFACTURER or USER. */
    @NotBlank(message = "targetType is required")
    @Size(max = 32, message = "Unknown targetType")
    private String targetType;

    @NotBlank(message = "targetId is required")
    @Size(max = 64, message = "targetId is too long")
    private String targetId;

    /** SPAM, SCAM, OFFENSIVE, INAPPROPRIATE, IP or OTHER. */
    @NotBlank(message = "reason is required")
    @Size(max = 32, message = "Unknown reason")
    private String reason;

    @Size(max = 1000, message = "Details must be at most 1000 characters")
    private String details;
}