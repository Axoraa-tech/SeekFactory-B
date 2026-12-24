package seekfactory.axoraa.dto.Response.pricing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import seekfactory.axoraa.enums.BillingPeriod;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BuyerPlanResponse {
    /** Lower case: free, pro, enterprise */
    private String code;
    private String name;
    private BigDecimal priceInr;
    private BigDecimal priceCny;
    /** ONE_TIME, MONTHLY or YEARLY: how the price is described to buyers. */
    private BillingPeriod billingPeriod;
    private List<String> features;
}
