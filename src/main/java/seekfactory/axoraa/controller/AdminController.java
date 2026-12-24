package seekfactory.axoraa.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import seekfactory.axoraa.services.BusinessLicenseService;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.AdminProductRow;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.AdminSeekRow;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.BuyerPlanPriceRequest;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.ManufacturerDetail;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.ManufacturerRow;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.Page;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.PlanRequest;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.PlanRow;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.RfqRow;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.RfqStatusRequest;
import seekfactory.axoraa.dto.Response.admin.AdminManagementDtos.UserRow;
import seekfactory.axoraa.dto.Response.common.ApiResponse;
import seekfactory.axoraa.dto.Response.pricing.BuyerPlanResponse;
import seekfactory.axoraa.services.services.AdminManagementService;
import seekfactory.axoraa.services.services.PricingService;
import seekfactory.axoraa.utils.SecurityUtils;

import java.util.List;

/**
 * Admin-only endpoints — requires ROLE_ADMIN authority.
 *
 * Provides platform administration capabilities:
 * - Search, filter and page users, manufacturers and RFQs
 * - Activate/deactivate user accounts
 * - Verify/unverify manufacturers and assign subscription plans
 * - Move RFQs through their status pipeline
 * - Manage subscription plans
 *
 * Double-protected: SecurityConfig restricts /api/v1/admin/** to ROLE_ADMIN,
 * AND each method has @PreAuthorize as defense-in-depth.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
@Tag(name = "Admin", description = "Platform administration (ROLE_ADMIN only)")
public class AdminController {

    private final AdminManagementService adminManagementService;
    private final BusinessLicenseService businessLicenseService;
    private final seekfactory.axoraa.services.services.MediaStorageService mediaStorageService;
    private final PricingService pricingService;
    private final seekfactory.axoraa.services.serviceImpl.ManufacturerPlanPrices manufacturerPlanPrices;

    /* ─── Users ─── */

    @GetMapping("/users")
    @Operation(summary = "Search and page registered users")
    public ResponseEntity<ApiResponse<Page<UserRow>>> listUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.listUsers(q, role, status, page, size)));
    }

    @PutMapping("/users/{id}/activate")
    @Operation(summary = "Set user active status")
    public ResponseEntity<ApiResponse<Void>> setUserActive(@PathVariable String id, @RequestParam boolean active) {
        adminManagementService.setUserActive(id, active, SecurityUtils.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.ok("User " + (active ? "activated" : "deactivated") + " successfully"));
    }

    /* ─── Manufacturers ─── */

    @GetMapping("/manufacturers")
    @Operation(summary = "Search and page manufacturers")
    public ResponseEntity<ApiResponse<Page<ManufacturerRow>>> listManufacturers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.listManufacturers(q, filter, page, size)));
    }

    @GetMapping("/manufacturers/{id}")
    @Operation(summary = "Full manufacturer application for the review screen")
    public ResponseEntity<ApiResponse<ManufacturerDetail>> getManufacturer(@PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.getManufacturer(id)));
    }

    @GetMapping("/manufacturers/{id}/license")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Operation(summary = "Open the business licence a manufacturer uploaded for verification")
    public ResponseEntity<org.springframework.core.io.Resource> manufacturerLicense(@PathVariable String id) {
        BusinessLicenseService.License license = businessLicenseService.forAdmin(id);
        return PrivateFiles.serve(mediaStorageService, license.namespace(), license.key(), license.file());
    }

    @PutMapping("/manufacturers/{id}/review")
    @Operation(summary = "Approve or reject a manufacturer (reason required to reject)")
    public ResponseEntity<ApiResponse<Void>> reviewManufacturer(
            @PathVariable String id,
            @RequestParam boolean approve,
            @RequestParam(required = false) String reason) {
        adminManagementService.reviewManufacturer(id, approve, reason, SecurityUtils.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.ok("Manufacturer " + (approve ? "approved" : "rejected") + " successfully"));
    }

    @PutMapping("/manufacturers/{id}/verify")
    @Operation(summary = "Set manufacturer verification status")
    public ResponseEntity<ApiResponse<Void>> setVerified(@PathVariable String id, @RequestParam boolean verified) {
        adminManagementService.setManufacturerVerified(id, verified);
        return ResponseEntity.ok(ApiResponse.ok("Manufacturer " + (verified ? "verified" : "unverified") + " successfully"));
    }

    @PutMapping("/manufacturers/{id}/plan")
    @Operation(summary = "Assign a subscription plan to a manufacturer (omit planId to remove)")
    public ResponseEntity<ApiResponse<Void>> setPlan(@PathVariable String id, @RequestParam(required = false) String planId) {
        adminManagementService.setManufacturerPlan(id, planId);
        return ResponseEntity.ok(ApiResponse.ok("Subscription plan updated successfully"));
    }

    /* ─── Content moderation ─── */

    @GetMapping("/content/seeks")
    @Operation(summary = "Search and page all video seeks (listed and paused), newest first")
    public ResponseEntity<ApiResponse<Page<AdminSeekRow>>> listSeeks(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.listSeeks(q, page, size)));
    }

    @DeleteMapping("/content/seeks/{id}")
    @Operation(summary = "Permanently delete a video seek")
    public ResponseEntity<ApiResponse<Void>> deleteSeek(@PathVariable String id) {
        adminManagementService.deleteSeek(id);
        return ResponseEntity.ok(ApiResponse.ok("Seek deleted successfully"));
    }

    @GetMapping("/content/products")
    @Operation(summary = "Search and page live products (listed and paused), newest first")
    public ResponseEntity<ApiResponse<Page<AdminProductRow>>> listProducts(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.listProducts(q, page, size)));
    }

    @DeleteMapping("/content/products/{id}")
    @Operation(summary = "Remove a product from the marketplace (soft delete)")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(@PathVariable String id) {
        adminManagementService.deleteProduct(id);
        return ResponseEntity.ok(ApiResponse.ok("Product deleted successfully"));
    }

    /* ─── RFQs ─── */

    @GetMapping("/rfqs")
    @Operation(summary = "Search and page RFQs")
    public ResponseEntity<ApiResponse<Page<RfqRow>>> listRfqs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.listRfqs(q, status, page, size)));
    }

    @PutMapping("/rfqs/{id}/status")
    @Operation(summary = "Move an RFQ to a new status")
    public ResponseEntity<ApiResponse<Void>> setRfqStatus(@PathVariable String id, @Valid @RequestBody RfqStatusRequest request) {
        adminManagementService.setRfqStatus(id, request.status());
        return ResponseEntity.ok(ApiResponse.ok("RFQ status updated successfully"));
    }

    /* ─── Buyer plans ─── */

    @GetMapping("/pricing/buyer-plans")
    @Operation(summary = "List buyer membership plans with INR and CNY prices")
    public ResponseEntity<ApiResponse<List<BuyerPlanResponse>>> listBuyerPlans() {
        return ResponseEntity.ok(ApiResponse.of(pricingService.getBuyerPlans()));
    }

    @PutMapping("/pricing/buyer-plans/{code}")
    @Operation(summary = "Set the INR and CNY price of a buyer plan, and optionally its name and billing period")
    public ResponseEntity<ApiResponse<Void>> updateBuyerPlanPrices(
            @PathVariable String code, @Valid @RequestBody BuyerPlanPriceRequest request) {
        pricingService.updateBuyerPlan(code, request.priceInr(), request.priceCny(), request.name(), request.billingPeriod());
        return ResponseEntity.ok(ApiResponse.ok("Buyer plan updated successfully"));
    }

    /* ─── Factory membership plans ─── */

    @GetMapping("/pricing/manufacturer-plans")
    @Operation(summary = "List factory membership plans with their annual USD price")
    public ResponseEntity<ApiResponse<List<seekfactory.axoraa.dto.Response.pricing.ManufacturerPlanResponse>>> listManufacturerPlans() {
        return ResponseEntity.ok(ApiResponse.of(manufacturerPlanPrices.list()));
    }

    @PutMapping("/pricing/manufacturer-plans/{code}")
    @Operation(summary = "Set a factory membership plan's yearly USD price, product and video limits (1000 = unlimited), "
            + "and for Basic how many approved factories get it free; omitted limits stay as they are")
    public ResponseEntity<ApiResponse<Void>> updateManufacturerPlanPrice(
            @PathVariable String code, @Valid @RequestBody ManufacturerPlanPriceRequest request) {
        manufacturerPlanPrices.update(code, request.priceUsd(), request.productLimit(), request.videoLimit(),
                request.freeSlots());
        return ResponseEntity.ok(ApiResponse.ok("Factory plan updated successfully"));
    }

    public record ManufacturerPlanPriceRequest(
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.DecimalMin("0.00") java.math.BigDecimal priceUsd,
            Integer productLimit,
            Integer videoLimit,
            Integer freeSlots) {}

    /* ─── Pricing plans ─── */

    @GetMapping("/pricing/plans")
    @Operation(summary = "List subscription plans with usage")
    public ResponseEntity<ApiResponse<List<PlanRow>>> listPlans() {
        return ResponseEntity.ok(ApiResponse.of(adminManagementService.listPlans()));
    }

    @PostMapping("/pricing/plans")
    @Operation(summary = "Create a subscription plan")
    public ResponseEntity<ApiResponse<Void>> createPlan(@Valid @RequestBody PlanRequest request) {
        adminManagementService.createPlan(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Plan created successfully"));
    }

    @PutMapping("/pricing/plans/{id}")
    @Operation(summary = "Update a subscription plan")
    public ResponseEntity<ApiResponse<Void>> updatePlan(@PathVariable String id, @Valid @RequestBody PlanRequest request) {
        adminManagementService.updatePlan(id, request);
        return ResponseEntity.ok(ApiResponse.ok("Plan updated successfully"));
    }

    @DeleteMapping("/pricing/plans/{id}")
    @Operation(summary = "Delete an unused subscription plan")
    public ResponseEntity<ApiResponse<Void>> deletePlan(@PathVariable String id) {
        adminManagementService.deletePlan(id);
        return ResponseEntity.ok(ApiResponse.ok("Plan deleted successfully"));
    }
}
