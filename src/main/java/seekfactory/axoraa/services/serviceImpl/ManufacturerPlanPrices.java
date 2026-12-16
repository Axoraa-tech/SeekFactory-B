package seekfactory.axoraa.services.serviceImpl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import seekfactory.axoraa.dto.Response.pricing.ManufacturerPlanResponse;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.enums.ManufacturerPlan;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What each factory membership plan costs and allows, as set by admins (Admin > Pricing Config):
 * the yearly USD price, how many products and video seeks a factory on the plan may post, and for
 * the Basic listing how many approved factories get it free. Anything not stored (or the table not
 * migrated yet) falls back to the built-in values in {@link ManufacturerPlan}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ManufacturerPlanPrices {

    /** A paid Basic listing stays paid for this long after the admin approves the payment. */
    static final Duration BASIC_PAID_PERIOD = Duration.ofDays(365);

    private final JdbcTemplate jdbcTemplate;

    /** One plan's settings. Limits of {@link ProductLimitService#MAX_LIMIT} mean unlimited. */
    public record Settings(BigDecimal priceUsd, int productLimit, int videoLimit, Integer freeSlots) {}

    /**
     * Whether a factory has to pay for its Basic listing: Basic costs money (price above 0), the
     * factory is past the free places (approved factories that joined before it, plus itself), and
     * it has not paid within the last year.
     */
    public record BasicFee(boolean due, BigDecimal priceUsd, Instant paidUntil) {}

    public Settings settings(ManufacturerPlan plan) {
        return stored().getOrDefault(plan.name(), defaults(plan));
    }

    public BigDecimal priceUsd(ManufacturerPlan plan) {
        return settings(plan).priceUsd();
    }

    public int productLimit(ManufacturerPlan plan) {
        return settings(plan).productLimit();
    }

    public int videoLimit(ManufacturerPlan plan) {
        return settings(plan).videoLimit();
    }

    public List<ManufacturerPlanResponse> list() {
        Map<String, Settings> stored = stored();
        return Arrays.stream(ManufacturerPlan.values())
                .map(p -> {
                    Settings s = stored.getOrDefault(p.name(), defaults(p));
                    Integer used = p == ManufacturerPlan.BASIC ? approvedFactories() : null;
                    return new ManufacturerPlanResponse(p.name().toLowerCase(), p.displayName(), s.priceUsd(),
                            s.productLimit(), s.videoLimit(), s.freeSlots(), used);
                })
                .toList();
    }

    /** Price only (older admin clients); the limits stay as they are. */
    public void setPriceUsd(String code, BigDecimal priceUsd) {
        update(code, priceUsd, null, null, null);
    }

    /**
     * Saves a plan. A null limit or free-place count keeps the current value. Factories on the plan
     * whose product limit was the plan's old limit move to the new one; limits an admin set by hand
     * for one factory are left alone, and lowering a limit never removes products already listed.
     */
    @Transactional
    public void update(String code, BigDecimal priceUsd, Integer productLimit, Integer videoLimit, Integer freeSlots) {
        ManufacturerPlan plan = ManufacturerPlan.parse(code)
                .orElseThrow(() -> new ResourceNotFoundException("ManufacturerPlan", "code", code));
        if (priceUsd == null || priceUsd.signum() < 0) {
            throw new BadRequestException("Price must be 0 or more");
        }
        int max = ProductLimitService.MAX_LIMIT;
        if (productLimit != null && (productLimit < 1 || productLimit > max)) {
            throw new BadRequestException("Products must be between 1 and " + max);
        }
        if (videoLimit != null && (videoLimit < 0 || videoLimit > max)) {
            throw new BadRequestException("Videos must be between 0 and " + max);
        }
        if (freeSlots != null && plan != ManufacturerPlan.BASIC) {
            throw new BadRequestException("Free places apply to the Basic listing only");
        }
        if (freeSlots != null && freeSlots < 0) {
            throw new BadRequestException("Free places must be 0 or more");
        }

        Settings current = settings(plan);
        int products = productLimit != null ? productLimit : current.productLimit();
        int videos = videoLimit != null ? videoLimit : current.videoLimit();
        Integer slots = plan == ManufacturerPlan.BASIC ? (freeSlots != null ? freeSlots : current.freeSlots()) : null;
        jdbcTemplate.update("""
                INSERT INTO manufacturer_plan_prices (code, price_usd, product_limit, video_limit, free_slots, updated_at)
                VALUES (?, ?, ?, ?, ?, NOW())
                ON CONFLICT (code) DO UPDATE SET price_usd = EXCLUDED.price_usd, product_limit = EXCLUDED.product_limit,
                    video_limit = EXCLUDED.video_limit, free_slots = EXCLUDED.free_slots, updated_at = NOW()
                """, plan.name(), priceUsd, products, videos, slots);

        int moved = 0;
        if (products != current.productLimit()) {
            moved = jdbcTemplate.update("""
                    UPDATE manufacturers SET product_limit = ?, updated_at = NOW()
                    WHERE membership_plan = ? AND product_limit = ?""", products, plan.name(), current.productLimit());
        }
        log.info("Manufacturer plan {} set to USD {}, {} products, {} videos, free places {} ({} factories moved to the new product limit)",
                plan, priceUsd, products, videos, slots, moved);
    }

    /** Basic listing fee for one factory; never due on a paid plan or while Basic is free. */
    public BasicFee basicFee(Manufacturer manufacturer) {
        Settings basic = settings(ManufacturerPlan.BASIC);
        if (ManufacturerPlan.of(manufacturer.getMembershipPlan()) != ManufacturerPlan.BASIC
                || basic.priceUsd().signum() <= 0) {
            return new BasicFee(false, basic.priceUsd(), null);
        }
        Instant paidUntil = null;
        try {
            Timestamp approved = jdbcTemplate.queryForObject("""
                    SELECT MAX(reviewed_at) FROM plan_payments
                    WHERE manufacturer_id = ? AND manufacturer_plan = 'BASIC' AND status = 'APPROVED'""",
                    Timestamp.class, manufacturer.getId());
            if (approved != null) paidUntil = approved.toInstant().plus(BASIC_PAID_PERIOD);
        } catch (RuntimeException e) {
            log.warn("Could not read Basic payments of {}: {}", manufacturer.getId(), e.getMessage());
        }
        if (paidUntil != null && paidUntil.isAfter(Instant.now())) {
            return new BasicFee(false, basic.priceUsd(), paidUntil);
        }
        int freeSlots = basic.freeSlots() != null ? basic.freeSlots() : ManufacturerPlan.BASIC_FREE_SLOTS;
        return new BasicFee(placeOf(manufacturer) > freeSlots, basic.priceUsd(), paidUntil);
    }

    /** 1 for the first factory: approved factories that joined before this one, plus one. */
    int placeOf(Manufacturer manufacturer) {
        Integer before = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM manufacturers
                WHERE (verification_status = 'APPROVED' OR verified) AND id <> ?
                  AND created_at < COALESCE((SELECT created_at FROM manufacturers WHERE id = ?), NOW())""",
                Integer.class, manufacturer.getId(), manufacturer.getId());
        return (before != null ? before : 0) + 1;
    }

    /** Factories that took a free Basic place so far (approved accounts); null if unknown. */
    private Integer approvedFactories() {
        try {
            return jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM manufacturers WHERE verification_status = 'APPROVED' OR verified", Integer.class);
        } catch (RuntimeException e) {
            log.warn("Could not count approved factories: {}", e.getMessage());
            return null;
        }
    }

    private static Settings defaults(ManufacturerPlan plan) {
        return new Settings(plan.priceUsd(), plan.productLimit(), plan.videoLimit(),
                plan == ManufacturerPlan.BASIC ? ManufacturerPlan.BASIC_FREE_SLOTS : null);
    }

    private Map<String, Settings> stored() {
        Map<String, Settings> settings = new HashMap<>();
        try {
            jdbcTemplate.query("SELECT code, price_usd, product_limit, video_limit, free_slots FROM manufacturer_plan_prices",
                    rs -> {
                        ManufacturerPlan plan = ManufacturerPlan.parse(rs.getString("code")).orElse(null);
                        if (plan == null) return;
                        Settings fallback = defaults(plan);
                        BigDecimal price = rs.getBigDecimal("price_usd");
                        Integer products = rs.getObject("product_limit", Integer.class);
                        Integer videos = rs.getObject("video_limit", Integer.class);
                        Integer slots = rs.getObject("free_slots", Integer.class);
                        settings.put(plan.name(), new Settings(
                                price != null ? price : fallback.priceUsd(),
                                products != null ? products : fallback.productLimit(),
                                videos != null ? videos : fallback.videoLimit(),
                                plan == ManufacturerPlan.BASIC ? (slots != null ? slots : fallback.freeSlots()) : null));
                    });
        } catch (RuntimeException e) {
            log.warn("Manufacturer plan settings unavailable, using defaults: {}", e.getMessage());
        }
        return settings;
    }
}
