package seekfactory.axoraa.entity;


import jakarta.persistence.*;
import lombok.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import seekfactory.axoraa.dto.common.FactoryCertificate;
import seekfactory.axoraa.enums.VerificationStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Represents a verified manufacturing plant / factory on the platform.
 *
 * Each manufacturer is linked 1:1 to a User with ROLE_SUPPLIER.
 * Has many-to-many relationship with Categories (the types of machinery they produce).
 * Export countries stored as an @ElementCollection for simple string storage.
 */

@Entity
@Table(name = "manufacturers", indexes = { @Index(name = "idx_manufacturers_slug", columnList = "slug"), @Index(name = "idx_manufacturers_verified", columnList = "verified"),
        @Index(name = "idx_manufacturers_verification_status", columnList = "verification_status")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Manufacturer extends BaseEntity{

    public static final int DEFAULT_PRODUCT_LIMIT = 3;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", unique = true)
    private User user;

    @Column(name = "slug", length = 128, unique = true, nullable = false)
    private String slug;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "logo_url", columnDefinition = "TEXT")
    private String logoUrl;

    @Column(name = "cover_url", columnDefinition = "TEXT")
    private String coverUrl;

    @Column(name = "country", length = 100, nullable = false)
    private String country;

    @Column(name = "location", nullable = false)
    private String location;

    @Column(name = "verified", nullable = false)
    @Builder.Default
    private Boolean verified = false;

    @Column(name = "premium", nullable = false)
    @Builder.Default
    private Boolean premium = false;

    /** Business licence uploaded with the verification form: a private file key (see V38). */
    @Column(name = "business_license_key", length = 255)
    private String businessLicenseKey;

    @Column(name = "business_license_name", length = 255)
    private String businessLicenseName;

    @Column(name = "business_license_uploaded_at")
    private java.time.Instant businessLicenseUploadedAt;

    /** Membership plan (see ManufacturerPlan), set when an admin approves the factory's plan payment. */
    @Column(name = "membership_plan", nullable = false, length = 32)
    @Builder.Default
    private String membershipPlan = "BASIC";

    /** Live (not deleted) products this factory may hold; raised manually by an admin. */
    @Column(name = "product_limit", nullable = false)
    @Builder.Default
    private Integer productLimit = DEFAULT_PRODUCT_LIMIT;

    /** One optional factory tour / chairman video shown on the profile. */
    @Column(name = "profile_video_url", columnDefinition = "TEXT")
    private String profileVideoUrl;

    @Column(name = "years_established", nullable = false)
    @Builder.Default
    private Integer yearsEstablished = 2000;

    @Column(name = "factory_size", length = 100)
    private String factorySize;

    @Column(name = "employees", length = 100)
    private String employees;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "follower_count", nullable = false)
    @Builder.Default
    private Integer followerCount = 0;

    @Column(name = "chairman_name")
    private String chairmanName;

    @Column(name = "website_url", columnDefinition = "TEXT")
    private String websiteUrl;

    /** Free-form range as the seller states it, e.g. "USD 5-10 Million". */
    @Column(name = "annual_turnover", length = 64)
    private String annualTurnover;

    @Column(name = "production_lines")
    private Integer productionLines;

    /** Certificate documents shown on the profile (V14). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "certificates", columnDefinition = "jsonb", nullable = false)
    @Builder.Default
    private List<FactoryCertificate> certificates = new ArrayList<>();

    // ─── Admin review
    //
    // `verified` remains the badge/visibility flag the rest of the app reads;
    // `verificationStatus` carries the review lifecycle around it, so a rejected
    // factory is distinguishable from one that has simply not been looked at yet.

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", length = 20, nullable = false)
    @Builder.Default
    private VerificationStatus verificationStatus = VerificationStatus.PENDING;

    /** Id of the admin who approved or rejected; null while pending. */
    @Column(name = "reviewed_by", length = 64)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** Why the application was declined. Shown to the manufacturer. */
    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    // ─── Verification submission
    //
    // Details the factory supplies for review. Documents are not stored yet;
    // there is no upload pipeline in the platform.

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "company_reg_number", length = 120)
    private String companyRegNumber;

    @Column(name = "tax_id", length = 120)
    private String taxId;

    @Column(name = "registration_date", length = 40)
    private String registrationDate;

    @Column(name = "factory_address", columnDefinition = "TEXT")
    private String factoryAddress;

    @ElementCollection
    @CollectionTable(name = "manufacturer_certifications", joinColumns = @JoinColumn(name = "manufacturer_id"))
    @Column(name = "certification")
    @Builder.Default
    private Set<String> certifications = new HashSet<>();

    // ─── Export Countries (ElementCollection)

    @ElementCollection
    @CollectionTable(name = "manufacturer_export_countries", joinColumns = @JoinColumn(name = "manufacturer_id"))
    @Column(name = "country_name")
    @Builder.Default
    private Set<String> exportCountries = new HashSet<>();

    // ─── Category Associations (ManyToMany)

    @ManyToMany
    @JoinTable(name = "manufacturer_categories", joinColumns = @JoinColumn(name = "manufacturer_id"), inverseJoinColumns = @JoinColumn(name = "category_id"))
    @Builder.Default
    private Set<Category> categories = new HashSet<>();

    // ─── Products

    // ─── Subscription Plan
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscription_id")
    private SubscriptionPlan subscriptionPlan;
}
