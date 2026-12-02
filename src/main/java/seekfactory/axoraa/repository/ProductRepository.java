package seekfactory.axoraa.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import seekfactory.axoraa.entity.Product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, String> {

    /** Keep media referenced by any product, including a paused/soft-deleted product. */
    boolean existsByVideoUrl(String videoUrl);

    /** Conservative retention for absolute API/CDN aliases of the same uploaded media key. */
    boolean existsByVideoUrlContaining(String mediaKey);


    /** Serialize like toggles for this product across requests before reading viewer state/counts. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findForLike(@Param("id") String id);

    Optional<Product> findBySlug(String slug);

    List<Product> findByCategoryIdInAndIsActiveTrueAndListedTrueAndManufacturerVerifiedTrueOrderByCreatedAtDesc(Collection<String> categoryIds);

    /**
     * Buyer search. Pass "%" to match everything; pass allCategories=true to skip the category filter
     * (categoryIds must still be non-empty for the query to render).
     */
    @Query("""
            SELECT p FROM Product p
            WHERE p.isActive = true AND p.listed = true AND p.manufacturer.verified = true
              AND (LOWER(p.name) LIKE :pattern OR LOWER(COALESCE(p.description, '')) LIKE :pattern
                   OR LOWER(p.manufacturer.name) LIKE :pattern)
              AND (:allCategories = true OR p.category.id IN :categoryIds)
            ORDER BY p.createdAt DESC
            """)
    List<Product> search(@Param("pattern") String pattern,
                         @Param("allCategories") boolean allCategories,
                         @Param("categoryIds") Collection<String> categoryIds,
                         Pageable pageable);

    List<Product> findByManufacturerIdAndIsActiveTrue(String manufacturerId);

    long countByManufacturerIdAndIsActiveTrue(String manufacturerId);

    /** Buyer-facing: not deleted and not paused by the seller. */
    List<Product> findByManufacturerIdAndIsActiveTrueAndListedTrue(String manufacturerId);

    @Query("SELECT p FROM Product p WHERE p.isActive = true AND p.listed = true AND p.manufacturer.verified = true ORDER BY p.createdAt DESC")
    List<Product> findTrending(Pageable pageable);

    interface CategoryListingCount {
        String getCategoryId();
        long getListingCount();
    }

    /** Same visibility predicate as the public catalogue; aggregate without loading products/media. */
    @Query("""
            SELECT p.category.id AS categoryId, COUNT(p) AS listingCount FROM Product p
            WHERE p.isActive = true AND p.listed = true AND p.manufacturer.verified = true
            GROUP BY p.category.id
            """)
    List<CategoryListingCount> countVisibleByCategory();

    /** Every buyer-visible product, newest first (the feed's complete catalogue). */
    @Query("SELECT p FROM Product p WHERE p.isActive = true AND p.listed = true AND p.manufacturer.verified = true ORDER BY p.createdAt DESC")
    List<Product> findAllVisible();

    /** Buyer-visible products in any of the categories, newest first. */
    @Query("""
            SELECT p FROM Product p
            WHERE p.isActive = true AND p.listed = true AND p.manufacturer.verified = true
              AND p.category.id IN :categoryIds
            ORDER BY p.createdAt DESC
            """)
    List<Product> findVisibleInCategories(@Param("categoryIds") Collection<String> categoryIds, Pageable pageable);

    List<Product> findByManufacturerIdAndIdNot(String manufacturerId, String excludeId);

    /** Every product in a category, whatever its status (live, paused, deleted). */
    @Query("SELECT count(p) FROM Product p WHERE p.category.id = :categoryId")
    long countAllInCategory(@Param("categoryId") String categoryId);

    /** Moves every product of one category into another (before the first is deleted). */
    @Modifying
    @Query("UPDATE Product p SET p.category = :to WHERE p.category = :from")
    int moveCategory(@Param("from") seekfactory.axoraa.entity.Category from, @Param("to") seekfactory.axoraa.entity.Category to);
}
