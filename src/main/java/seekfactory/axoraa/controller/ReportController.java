package seekfactory.axoraa.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import seekfactory.axoraa.dto.Request.moderation.BlockRequest;
import seekfactory.axoraa.dto.Request.moderation.ReportCreateRequest;
import seekfactory.axoraa.dto.Response.common.ApiResponse;
import seekfactory.axoraa.dto.Response.moderation.BlockedAccountResponse;
import seekfactory.axoraa.dto.Response.moderation.ReportCreatedResponse;
import seekfactory.axoraa.services.serviceImpl.BlockService;
import seekfactory.axoraa.services.serviceImpl.ReportService;
import seekfactory.axoraa.utils.SecurityUtils;

import java.util.List;
import java.util.Map;

/** Reporting content and blocking accounts. Any signed-in user (SecurityConfig: authenticated). */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Safety", description = "Report content and block accounts")
public class ReportController {

    private final ReportService reportService;
    private final BlockService blockService;

    @PostMapping("/reports")
    @Operation(summary = "Report a seek, product, comment, message, manufacturer or user (201; 200 when already reported and open)")
    public ResponseEntity<ApiResponse<ReportCreatedResponse>> report(@Valid @RequestBody ReportCreateRequest body) {
        ReportService.Filed filed = reportService.create(SecurityUtils.getCurrentUserId(), body);
        return ResponseEntity.status(filed.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ApiResponse.of(filed.report(), filed.created() ? "Report received" : "Already reported"));
    }

    @GetMapping("/blocks")
    @Operation(summary = "Accounts I blocked, newest first")
    public ResponseEntity<ApiResponse<List<BlockedAccountResponse>>> blocks() {
        return ResponseEntity.ok(ApiResponse.of(blockService.list(SecurityUtils.getCurrentUserId())));
    }

    @PostMapping("/blocks")
    @Operation(summary = "Block a user ({userId}) or a factory's owner ({manufacturerId}); idempotent")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> block(@Valid @RequestBody BlockRequest body) {
        blockService.block(SecurityUtils.getCurrentUserId(), body);
        return ResponseEntity.ok(ApiResponse.of(Map.of("blocked", true), "Blocked"));
    }

    @DeleteMapping("/blocks/{userId}")
    @Operation(summary = "Unblock a user; idempotent")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> unblock(@PathVariable String userId) {
        blockService.unblock(SecurityUtils.getCurrentUserId(), userId);
        return ResponseEntity.ok(ApiResponse.of(Map.of("blocked", false), "Unblocked"));
    }
}