package seekfactory.axoraa.dto.Response.plan;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The manufacturer's allowance: live products and the limit, video seeks and the plan's video
 * limit (1000 = unlimited), the latest product-limit request (null if none was ever made), and
 * whether the Basic listing fee is due.
 *
 * @param membershipPlan  plan code, lower case: basic, premium, vip or strategic
 * @param basicFeeDue     true when this Basic factory is past the free places and has not paid this year
 * @param basicPriceUsd   the Basic listing's yearly price
 * @param basicPaidUntil  end of the paid year, when the factory paid for Basic; null otherwise
 */
public record ProductUsageResponse(
        int productCount, int productLimit, boolean canAddProduct, ProductLimitRequestResponse latestRequest,
        String membershipPlan, int videoCount, int videoLimit, boolean canAddVideo,
        boolean basicFeeDue, BigDecimal basicPriceUsd, Instant basicPaidUntil) {}
