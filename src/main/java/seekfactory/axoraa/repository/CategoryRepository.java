package seekfactory.axoraa.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import seekfactory.axoraa.entity.Category;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CategoryRepository extends JpaRepository<Category, String> {

    Optional<Category> findBySlug(String slug);

    List<Category> findByParentIsNullOrderByNameAsc(); //Root categories

    List<Category> findByParentIdOrderByNameAsc(String parentId); // Children of a parent

    List<Category> findByParentIdIn(Collection<String> parentIds); // Children of several parents, one query


    /**
     * Deletes one category row directly. Not {@code delete(entity)}: a subcategory still listed in its
     * loaded parent's children (cascade ALL) would be saved again at flush and silently survive.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("DELETE FROM Category c WHERE c.id = :id")
    int deleteRow(@org.springframework.data.repository.query.Param("id") String id);
}
