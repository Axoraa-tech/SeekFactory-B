package seekfactory.axoraa.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import seekfactory.axoraa.dto.Request.moderation.ReportDecisionRequest;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.Page;
import seekfactory.axoraa.dto.Response.common.ApiResponse;
import seekfactory.axoraa.dto.Response.moderation.AdminReportRow;
import seekfactory.axoraa.services.serviceImpl.ReportService;
import seekfactory.axoraa.utils.SecurityUtils;

/** Review of user reports: resolve (optionally taking the content down) or dismiss. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
@Tag(name = "Admin", description = "Platform administration (ROLE_ADMIN only)")
public class AdminReportController {

    private final ReportService reportService;

    @GetMapping("/reports")
    @Operation(summary = "Reports (status: OPEN, RESOLVED, DISMISSED or ALL; type: a target type), newest first")
    public ResponseEntity<ApiResponse<Page<AdminReportRow>>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.of(reportService.list(status, type, q, page, size)));
    }

    @PutMapping("/reports/{id}")
    @Operation(summary = "Resolve or dismiss a report; removeContent (with RESOLVED) takes the content down")
    public ResponseEntity<ApiResponse<AdminReportRow>> decide(
            @PathVariable String id, @Valid @RequestBody ReportDecisionRequest body) {
        return ResponseEntity.ok(ApiResponse.of(
                reportService.decide(id, body, SecurityUtils.getCurrentUserId()), "Report updated"));
    }
}