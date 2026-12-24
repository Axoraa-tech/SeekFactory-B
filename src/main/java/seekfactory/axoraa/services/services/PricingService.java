package seekfactory.axoraa.services.services;

import seekfactory.axoraa.dto.Response.pricing.BuyerPlanResponse;
import seekfactory.axoraa.dto.Response.pricing.SubscriptionPlanResponse;
import seekfactory.axoraa.enums.BillingPeriod;

import java.math.BigDecimal;
import java.util.List;

public interface PricingService {
    List<SubscriptionPlanResponse> getAllPlans();

    /** Buyer membership plans (free, pro, enterprise) with INR and CNY prices. */
    List<BuyerPlanResponse> getBuyerPlans();

    /**
     * Admin: sets the INR and CNY price of a buyer plan (code is case-insensitive) and, when given,
     * the name buyers see and the billing period. A blank name or null period keeps the current one.
     */
    void updateBuyerPlan(String code, BigDecimal priceInr, BigDecimal priceCny, String name, BillingPeriod billingPeriod);

    void upgradeManufacturerSubscription(String manufacturerId, String subscriptionId);
}
