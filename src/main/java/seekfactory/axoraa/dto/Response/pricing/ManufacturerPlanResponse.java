package seekfactory.axoraa.dto.Response.pricing;

import java.math.BigDecimal;

/** A factory membership plan as the seller hub and the admin show it: annual price in USD. */
public record ManufacturerPlanResponse(String code, String name, BigDecimal priceUsd, int productLimit) {}
