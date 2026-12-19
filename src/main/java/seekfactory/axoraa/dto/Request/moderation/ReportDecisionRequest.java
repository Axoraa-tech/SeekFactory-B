package seekfactory.axoraa.dto.Request.moderation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Admin decision on a report. {@code removeContent} is only allowed with RESOLVED. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportDecisionRequest {

    /** RESOLVED or DISMISSED. */
    @NotBlank(message = "status is required")
    @Size(max = 16, message = "status must be RESOLVED or DISMISSED")
    private String status;

    @Size(max = 1000, message = "Note must be at most 1000 characters")
    private String note;

    private Boolean removeContent;
}