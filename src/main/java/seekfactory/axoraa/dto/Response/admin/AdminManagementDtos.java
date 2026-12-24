package seekfactory.axoraa.dto.Response.admin;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import seekfactory.axoraa.enums.BillingPeriod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Request/response shapes for the admin management screens (users, manufacturers, RFQs, pricing).
 */
public final class AdminManagementDtos {

    private AdminManagementDtos() {}

    /** A page of rows plus per-filter counts so the UI can label its filter chips. */
    public record Page<T>(List<T> items, long total, int page, int size, Map<String, Long> counts) {}

    public record UserRow(
            String id, String name, String email, String phone, String role, String authProvider,
            String companyName, String country, boolean active, boolean totpEnabled,
            String manufacturerId, String manufacturerName, long rfqCount, Instant createdAt) {}

    public record ManufacturerRow(
            String id, String slug, String name, String logoUrl, String country, String location,
            boolean verified, boolean premium, String planId, String planName,
            String ownerName, String ownerEmail, String ownerPhone,
            long productCount, long reelCount, long quoteCount,
            int followerCount, Instant createdAt,
            String verificationStatus, Instant submittedAt) {}

    /**
     * Everything an admin needs to decide on one factory, in a single call.
     * Deliberately fuller than {@link ManufacturerRow}: the review screen shows the
     * whole application rather than the columns that fit in a table.
     */
    public record ManufacturerDetail(
            // identity
            String id, String slug, String name, String logoUrl, String coverUrl,
            // review state
            String verificationStatus, boolean verified, boolean premium,
            String reviewedBy, Instant reviewedAt, String rejectionReason, Instant submittedAt,
            // submitted business details
            String companyRegNumber, String taxId, String registrationDate, String factoryAddress,
            List<String> certifications,
            // profile
            String country, String location, Integer yearsEstablished, String factorySize,
            String employees, String description, String chairmanName, String websiteUrl,
            List<String> exportCountries, List<String> categories,
            // owner account
            String ownerId, String ownerName, String ownerEmail, String ownerPhone,
            String ownerCountry, String ownerCompanyName, Instant ownerJoinedAt,
            // activity
            long productCount, long reelCount, long quoteCount, int followerCount,
            String planId, String planName, Instant createdAt,
            // product allowance (live = not deleted) and the profile video
            int productLimit, long liveProductCount, String profileVideoUrl,
            // certificate documents the factory uploaded (title, issuer, number, dates, document)
            List<seekfactory.axoraa.dto.common.FactoryCertificate> certificateDocuments,
            // membership plan code (basic, premium, vip, strategic)
            String membershipPlan,
            // business licence uploaded for verification (file name; null when none), opened via .../license
            String businessLicenseName, Instant businessLicenseUploadedAt) {}

    public record RfqRow(
            String id, String referenceNumber, String productName, String quantity, String unit,
            String targetPrice, String currency, String incoterm, String companyName, String details,
            String categoryName, String buyerName, String buyerEmail, String status,
            long quoteCount, Instant createdAt) {}

    /** A video seek as listed on the admin content-moderation screen. */
    public record AdminSeekRow(
            String id, String title, String description, String posterUrl, String videoUrl,
            String manufacturerId, String manufacturerName, String manufacturerSlug,
            boolean listed, long views, long likes, long comments, Instant createdAt) {}

    /** A live (not deleted) product as listed on the admin content-moderation screen. */
    public record AdminProductRow(
            String id, String name, String slug, String imageUrl,
            String manufacturerId, String manufacturerName, String manufacturerSlug,
            BigDecimal priceInr, BigDecimal priceMaxInr, String unit, boolean listed, String stockStatus, Instant createdAt) {}

    public record PlanRow(
            String id, String name, BigDecimal priceUsd, String featuresJson,
            long manufacturerCount, Instant createdAt) {}

    public record RfqStatusRequest(@NotBlank String status) {}

    /** name and billingPeriod are optional: left out (or a blank name) keeps the plan's current one. */
    public record BuyerPlanPriceRequest(
            @NotNull @DecimalMin("0.00") BigDecimal priceInr,
            @NotNull @DecimalMin("0.00") BigDecimal priceCny,
            @Size(max = 100) String name,
            BillingPeriod billingPeriod) {}

    public record PlanRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin("0.00") BigDecimal priceUsd,
            List<@NotBlank @Size(max = 200) String> features) {}
}
