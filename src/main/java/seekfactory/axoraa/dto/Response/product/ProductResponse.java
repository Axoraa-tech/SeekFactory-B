package seekfactory.axoraa.dto.Response.product;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import seekfactory.axoraa.entity.PriceTier;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ProductResponse {

    private String id;
    private String slug;
    private String manufacturerId;
    private String name;
    private String imageUrl;
    private String description;
    private BigDecimal priceInr;
    /** Range maximum, or null for a single price (priceInr). */
    private BigDecimal priceMaxInr;
    private String unit;
    private String moq;
    private String categoryId;
    private Map<String, String> specs;
    /** Gallery in display order (first = imageUrl). */
    private List<String> imageUrls;
    /** One optional product gallery video, independent of Seeks. */
    private String videoUrl;

    private String datasheetUrl;
    private String datasheetName;
    /** false when the seller has paused the listing. */
    private Boolean listed;
    /** IN_STOCK | LOW_STOCK | OUT_OF_STOCK. */
    private String stockStatus;
    /** Bulk price breaks, ascending by minQty; empty when the factory set none. */
    private List<PriceTier> priceTiers;
    /** Viewer's own state; omitted for guests. */
    private Boolean savedByMe;
    /** Count of persisted product likes, populated by buyer catalog mapping. */
    private Long likesCount;
    /** Viewer's own product like; null for guests. */
    private Boolean likedByMe;
    /** Recorded product views (deduplicated per viewer), populated by buyer catalog mapping. */
    private Long viewsCount;
    /** Comments and replies on the product, populated by buyer catalog mapping. */
    private Long commentsCount;
}
