package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import seekfactory.axoraa.dto.Response.pricing.ManufacturerPlanResponse;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.enums.ManufacturerPlan;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
    void savesAValidPriceAndKeepsTheLimits() {
        prices.setPriceUsd("vip", new BigDecimal("12000"));
        verify(jdbc).update(contains("INSERT INTO manufacturer_plan_prices"), eq("VIP"), eq(new BigDecimal("12000")),
                eq(1000), eq(1000), isNull());
        // Same product limit: no factory is touched
        verify(jdbc, never()).update(contains("UPDATE manufacturers"), any(), any(), any());
    }

    @Test
    void basicListingCanBePricedWithLimitsAndFreePlaces() {
        prices.update("basic", new BigDecimal("300"), 3, 4, 500);
        verify(jdbc).update(contains("INSERT INTO manufacturer_plan_prices"), eq("BASIC"), eq(new BigDecimal("300")),
                eq(3), eq(4), eq(500));
    }

    @Test
    void factoriesOnTheOldLimitMoveToTheNewOne() throws Exception {
        stored("BASIC", "300");
        prices.update("basic", new BigDecimal("300"), 5, null, null);
        // Only factories still on the plan's old limit (3); limits set by hand stay as they are
        verify(jdbc).update(contains("UPDATE manufacturers SET product_limit = ?"), eq(5), eq("BASIC"), eq(3));
    }

    @Test
    void listShowsLimitsAndFreePlaces() throws Exception {
        stored("BASIC", "300");
        when(jdbc.queryForObject(contains("COUNT(*) FROM manufacturers"), eq(Integer.class))).thenReturn(412);
        ManufacturerPlanResponse basic = prices.list().get(0);
        assertThat(basic.priceUsd()).isEqualByComparingTo("300");
        assertThat(basic.productLimit()).isEqualTo(3);
        assertThat(basic.videoLimit()).isEqualTo(1000);
        assertThat(basic.freeSlots()).isEqualTo(500);
        assertThat(basic.freeSlotsUsed()).isEqualTo(412);
        assertThat(prices.list().get(1).freeSlots()).isNull();
    }

    @Test
    void rejectsBadChanges() {
        assertThatThrownBy(() -> prices.setPriceUsd("gold", BigDecimal.TEN)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> prices.setPriceUsd("premium", new BigDecimal("-1"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> prices.update("premium", BigDecimal.TEN, 0, null, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> prices.update("premium", BigDecimal.TEN, null, 1001, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> prices.update("premium", BigDecimal.TEN, null, null, 100))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("Basic listing only");
        assertThatThrownBy(() -> prices.update("basic", BigDecimal.TEN, null, null, -1)).isInstanceOf(BadRequestException.class);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private Manufacturer basicFactory() {
        Manufacturer m = Manufacturer.builder().name("Laser Works").build();
        m.setId("m1");
        return m;
    }

    @Test
    void basicFeeIsDueOnlyPastTheFreePlaces() throws Exception {
        stored("BASIC", "300");
        when(jdbc.queryForObject(contains("MAX(reviewed_at)"), eq(Timestamp.class), eq("m1"))).thenReturn(null);
        when(jdbc.queryForObject(contains("created_at <"), eq(Integer.class), eq("m1"), eq("m1"))).thenReturn(499);
        assertThat(prices.basicFee(basicFactory()).due()).isFalse(); // place 500 of 500

        when(jdbc.queryForObject(contains("created_at <"), eq(Integer.class), eq("m1"), eq("m1"))).thenReturn(500);
        var fee = prices.basicFee(basicFactory());
        assertThat(fee.due()).isTrue(); // the 501st factory
        assertThat(fee.priceUsd()).isEqualByComparingTo("300");
    }

    @Test
    void basicFeeIsNotDueWithinThePaidYearOrOnPaidPlansOrWhenFree() throws Exception {
        stored("BASIC", "300");
        when(jdbc.queryForObject(contains("created_at <"), eq(Integer.class), eq("m1"), eq("m1"))).thenReturn(900);
        Timestamp paid = Timestamp.from(Instant.now().minus(Duration.ofDays(30)));
        when(jdbc.queryForObject(contains("MAX(reviewed_at)"), eq(Timestamp.class), eq("m1"))).thenReturn(paid);
        var fee = prices.basicFee(basicFactory());
        assertThat(fee.due()).isFalse();
        assertThat(fee.paidUntil()).isAfter(Instant.now());

        // A year later it is due again
        when(jdbc.queryForObject(contains("MAX(reviewed_at)"), eq(Timestamp.class), eq("m1")))
                .thenReturn(Timestamp.from(Instant.now().minus(Duration.ofDays(400))));
        assertThat(prices.basicFee(basicFactory()).due()).isTrue();

        Manufacturer premium = basicFactory();
        premium.setMembershipPlan("PREMIUM");
        assertThat(prices.basicFee(premium).due()).isFalse();

        stored("BASIC", "0");
        assertThat(prices.basicFee(basicFactory()).due()).isFalse();
    }
}
