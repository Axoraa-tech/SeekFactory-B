package seekfactory.axoraa.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import seekfactory.axoraa.entity.UserBlock;

import java.util.List;

@Repository
public interface UserBlockRepository extends JpaRepository<UserBlock, String> {

    boolean existsByBlockerIdAndBlockedId(String blockerId, String blockedId);

    /** True when either user has blocked the other. */
    @Query("""
            SELECT COUNT(b) > 0 FROM UserBlock b
            WHERE (b.blocker.id = :a AND b.blocked.id = :b) OR (b.blocker.id = :b AND b.blocked.id = :a)
            """)
    boolean existsBetween(@Param("a") String userA, @Param("b") String userB);

    /** Ids of the users this user has blocked. */
    @Query("SELECT b.blocked.id FROM UserBlock b WHERE b.blocker.id = :blockerId")
    List<String> findBlockedUserIds(@Param("blockerId") String blockerId);

    @EntityGraph(attributePaths = {"blocked"})
    List<UserBlock> findByBlockerIdOrderByCreatedAtDesc(String blockerId);

    @Modifying
    @Query("DELETE FROM UserBlock b WHERE b.blocker.id = :blockerId AND b.blocked.id = :blockedId")
    int deletePair(@Param("blockerId") String blockerId, @Param("blockedId") String blockedId);
}
