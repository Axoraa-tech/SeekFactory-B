package seekfactory.axoraa.services.serviceImpl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import seekfactory.axoraa.dto.Response.pricing.ManufacturerPlanResponse;
import seekfactory.axoraa.enums.ManufacturerPlan;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Annual USD prices of the factory membership plans, set by admins. A plan with no stored row
 * (database not migrated yet) falls back to the price in {@link ManufacturerPlan}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ManufacturerPlanPrices {

    private final JdbcTemplate jdbcTemplate;

    public BigDecimal priceUsd(ManufacturerPlan plan) {
        return stored().getOrDefault(plan.name(), plan.priceUsd());
    }

    public List<ManufacturerPlanResponse> list() {
        Map<String, BigDecimal> prices = stored();
        return Arrays.stream(ManufacturerPlan.values())
                .map(p -> new ManufacturerPlanResponse(p.name().toLowerCase(), p.displayName(),
                        prices.getOrDefault(p.name(), p.priceUsd()), p.productLimit()))
                .toList();
    }

    public void setPriceUsd(String code, BigDecimal priceUsd) {
        ManufacturerPlan plan = ManufacturerPlan.parse(code)
                .orElseThrow(() -> new ResourceNotFoundException("ManufacturerPlan", "code", code));
        if (priceUsd == null || priceUsd.signum() < 0) {
            throw new BadRequestException("Price must be 0 or more");
        }
        if (plan == ManufacturerPlan.BASIC && priceUsd.signum() != 0) {
            throw new BadRequestException("The basic listing is free; its price cannot be changed");
        }
        jdbcTemplate.update("""
                INSERT INTO manufacturer_plan_prices (code, price_usd, updated_at) VALUES (?, ?, NOW())
                ON CONFLICT (code) DO UPDATE SET price_usd = EXCLUDED.price_usd, updated_at = NOW()
                """, plan.name(), priceUsd);
        log.info("Manufacturer plan {} price set to USD {}", plan, priceUsd);
    }

    private Map<String, BigDecimal> stored() {
        Map<String, BigDecimal> prices = new HashMap<>();
        try {
            jdbcTemplate.query("SELECT code, price_usd FROM manufacturer_plan_prices",
                    rs -> { prices.put(rs.getString("code"), rs.getBigDecimal("price_usd")); });
        } catch (RuntimeException e) {
            log.warn("Manufacturer plan prices unavailable, using defaults: {}", e.getMessage());
        }
        return prices;
    }
}
