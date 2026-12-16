package seekfactory.axoraa.repository.Reels;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import seekfactory.axoraa.entity.Reels.Reel;

import java.util.Collection;
import java.util.List;


import org.springframework.data.domain.Pageable;

@Repository
public interface ReelRepository extends JpaRepository<Reel, String> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reel r WHERE r.id = :id")
    java.util.Optional<Reel> findForUpdate(String id);

    List<Reel> findByManufacturerIdOrderByCreatedAtDesc(String manufacturerId);

    /** Every seek of a factory, paused ones included: they count against the plan's video limit. */
    long countByManufacturerId(String manufacturerId);

    /** Whether another seek still uses this video (before deleting its file). */
    boolean existsByVideoUrlAndIdNot(String videoUrl, String id);

    List<Reel> findByManufacturerIdAndListedTrueOrderByCreatedAtDesc(String manufacturerId);
    /** (id, views, likes, comments, shares, saves) for these seeks: current counters for a cached page. */
    @Query("SELECT r.id, r.viewsCount, r.likesCount, r.commentsCount, r.sharesCount, r.savesCount FROM Reel r WHERE r.id IN :ids")
    List<Object[]> findCounters(@Param("ids") java.util.Collection<String> ids);

    /** "For You": every seek from an approved factory, newest first. */
    // The manufacturer is joined in: one query per page instead of one lazy load per seek
    @Query("SELECT r FROM Reel r JOIN FETCH r.manufacturer m WHERE m.verified = true AND r.listed = true ORDER BY r.createdAt DESC")
    List<Reel> findVisibleFeed(Pageable pageable);

    /** "Following": seeks from approved factories the user follows. */
    @Query("""
            SELECT r FROM Reel r JOIN FETCH r.manufacturer m
            WHERE m.verified = true AND r.listed = true
              AND m.id IN (SELECT f.manufacturer.id FROM ManufacturerFollow f WHERE f.user.id = :userId)
            ORDER BY r.createdAt DESC
            """)
    List<Reel> findFollowingFeed(@Param("userId") String userId, Pageable pageable);

    /**
     * Buyer search over seek title, description, hashtags and factory name. A category matches when
     * a tagged product or the factory itself belongs to it.
     */
    @Query("""
            SELECT r FROM Reel r
            WHERE r.manufacturer.verified = true AND r.listed = true
              AND (LOWER(r.title) LIKE :pattern OR LOWER(COALESCE(r.description, '')) LIKE :pattern
                   OR LOWER(r.manufacturer.name) LIKE :pattern
                   OR EXISTS (SELECT 1 FROM Reel r2 JOIN r2.hashtags h WHERE r2 = r AND LOWER(h) LIKE :pattern))
              AND (:allCategories = true
                   OR EXISTS (SELECT 1 FROM Reel r3 JOIN r3.products p WHERE r3 = r AND p.category.id IN :categoryIds)
                   OR EXISTS (SELECT 1 FROM Manufacturer m JOIN m.categories c WHERE m = r.manufacturer AND c.id IN :categoryIds))
            ORDER BY r.createdAt DESC
            """)
    List<Reel> search(@Param("pattern") String pattern,
                      @Param("allCategories") boolean allCategories,
                      @Param("categoryIds") Collection<String> categoryIds,
                      Pageable pageable);

    @Modifying
    @Query("UPDATE Reel r SET r.sharesCount = r.sharesCount + 1 WHERE r.id = :reelId")
    int incrementSharesCount(@Param("reelId") String reelId);

    /** Atomic counter bump so concurrent views never lose updates. */
    @Modifying
    @Query("UPDATE Reel r SET r.viewsCount = r.viewsCount + 1 WHERE r.id = :reelId")
    int incrementViewsCount(@Param("reelId") String reelId);
}
