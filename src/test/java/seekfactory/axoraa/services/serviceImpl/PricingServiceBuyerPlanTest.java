package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import seekfactory.axoraa.enums.BillingPeriod;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.repository.SubscriptionPlanRepository;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class PricingServiceBuyerPlanTest {

    private static final String UPDATE =
            "UPDATE buyer_plans SET price_inr = ?, price_cny = ?, name = COALESCE(?, name),"
                    + " billing_period = COALESCE(?, billing_period) WHERE code = ?";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PricingServiceImpl pricing = new PricingServiceImpl(
            mock(SubscriptionPlanRepository.class), mock(ManufacturerRepository.class), jdbc);

    @Test
    void savesPricesTheNewNameAndTheBillingPeriod() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        pricing.updateBuyerPlan("free", new BigDecimal("5"), new BigDecimal("2"), "  Starter Buyer ", BillingPeriod.YEARLY);

        verify(jdbc).update(UPDATE, new BigDecimal("5"), new BigDecimal("2"), "Starter Buyer", "YEARLY", "FREE");
    }

    @Test
    void keepsTheCurrentNameAndBillingPeriodWhenNoneIsGiven() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        pricing.updateBuyerPlan("pro", BigDecimal.ONE, BigDecimal.TEN, null, null);
        pricing.updateBuyerPlan("pro", BigDecimal.ONE, BigDecimal.TEN, "   ", null);

        verify(jdbc, times(2)).update(eq(UPDATE), eq(BigDecimal.ONE), eq(BigDecimal.TEN), isNull(), isNull(), eq("PRO"));
    }

    @Test
    void unknownPlanIsNotFound() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);

        assertThatThrownBy(() -> pricing.updateBuyerPlan("gold", BigDecimal.ONE, BigDecimal.ONE, "Gold", null))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
