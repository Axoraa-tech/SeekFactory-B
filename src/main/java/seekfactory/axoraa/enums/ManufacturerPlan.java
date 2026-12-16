package seekfactory.axoraa.enums;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;

/**
 * Factory membership plans, as offered in the seller hub's "Global Enterprise Membership Plans".
 * Prices are annual, in USD. The values here are the built-in defaults; admins change price and
 * allowances per plan (ManufacturerPlanPrices), and payments are priced from that on the server (the
 * client never sends an amount). An approved payment activates the plan and raises the product limit
 * to at least the plan's limit; "unlimited" uses the highest limit the platform allows (1000).
 * Video seeks were never capped before admins could set a cap, so every plan starts unlimited.
 */
public enum ManufacturerPlan {
    /** Free for the first {@link #BASIC_FREE_SLOTS} approved factories; later ones pay the yearly fee. */
    BASIC("Basic Listing", new BigDecimal("300"), 3),
    PREMIUM("Premium", new BigDecimal("1000"), 20),
    VIP("VIP Global Partner", new BigDecimal("10000"), 1000),
    STRATEGIC("Strategic Global VIP", new BigDecimal("20000"), 1000);

    /** Approved factories that get the Basic listing free, unless an admin changes it. */
    public static final int BASIC_FREE_SLOTS = 500;
    private static final int UNLIMITED = 1000;

    private final String displayName;
    private final BigDecimal priceUsd;
    private final int productLimit;

    ManufacturerPlan(String displayName, BigDecimal priceUsd, int productLimit) {
        this.displayName = displayName;
        this.priceUsd = priceUsd;
        this.productLimit = productLimit;
    }

    public String displayName() { return displayName; }
    public BigDecimal priceUsd() { return priceUsd; }
    public int productLimit() { return productLimit; }
    public int videoLimit() { return UNLIMITED; }

    /** The plan for a code such as "premium" or "VIP"; empty when unknown. */
    public static Optional<ManufacturerPlan> parse(String code) {
        if (code == null) return Optional.empty();
        try {
            return Optional.of(valueOf(code.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** The stored plan of a factory; anything unknown or missing counts as BASIC. */
    public static ManufacturerPlan of(String stored) {
        return parse(stored).orElse(BASIC);
    }
}
