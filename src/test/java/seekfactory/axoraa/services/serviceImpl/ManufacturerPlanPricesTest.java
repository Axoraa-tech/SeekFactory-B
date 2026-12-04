package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import seekfactory.axoraa.dto.Response.pricing.ManufacturerPlanResponse;
import seekfactory.axoraa.enums.ManufacturerPlan;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;

import java.math.BigDecimal;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ManufacturerPlanPricesTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ManufacturerPlanPrices prices = new ManufacturerPlanPrices(jdbc);

    private void stored(String code, String price) throws Exception {
        doAnswer(inv -> {
            ResultSet rs = mock(ResultSet.class);
            when(rs.getString("code")).thenReturn(code);
            when(rs.getBigDecimal("price_usd")).thenReturn(new BigDecimal(price));
            ((RowCallbackHandler) inv.getArgument(1)).processRow(rs);
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class));
    }

    @Test
    void paymentsUseTheAdminPrice() throws Exception {
        stored("PREMIUM", "1500");
        assertThat(prices.priceUsd(ManufacturerPlan.PREMIUM)).isEqualByComparingTo("1500");
        // Plans without a stored row keep the built-in price
        assertThat(prices.priceUsd(ManufacturerPlan.VIP)).isEqualByComparingTo("10000");
    }

    @Test
    void listsEveryPlanInOrder() throws Exception {
        stored("STRATEGIC", "25000");
        assertThat(prices.list()).extracting(ManufacturerPlanResponse::code)
                .containsExactly("basic", "premium", "vip", "strategic");
        assertThat(prices.list().get(3).priceUsd()).isEqualByComparingTo("25000");
    }

    @Test
    void fallsBackToBuiltInPricesWhenTheTableIsMissing() {
        doThrow(new org.springframework.jdbc.BadSqlGrammarException("q", "SELECT", new java.sql.SQLException()))
                .when(jdbc).query(anyString(), any(RowCallbackHandler.class));
        assertThat(prices.priceUsd(ManufacturerPlan.PREMIUM)).isEqualByComparingTo("1000");
    }

    @Test
    void savesAValidPrice() {
        prices.setPriceUsd("vip", new BigDecimal("12000"));
        verify(jdbc).update(anyString(), eq("VIP"), eq(new BigDecimal("12000")));
    }

    @Test
    void rejectsBadChanges() {
        assertThatThrownBy(() -> prices.setPriceUsd("gold", BigDecimal.TEN)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> prices.setPriceUsd("premium", new BigDecimal("-1"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> prices.setPriceUsd("basic", BigDecimal.TEN)).isInstanceOf(BadRequestException.class);
        verify(jdbc, never()).update(anyString(), any(), any());
    }
}
