package seekfactory.axoraa.services.services;

import seekfactory.axoraa.dto.Response.category.CategoryResponse;

import java.util.List;

public interface CategoryService {

    List<CategoryResponse> listAll();

    List<CategoryResponse> listRoots();

    List<CategoryResponse> listChildren(String parentIdOrSlug);

    CategoryResponse getBySlug(String slug);

    /**
     * Puts sibling categories (all roots, or all children of one parent) in the given order:
     * the first id is shown first. Categories of that level left out keep no position and follow.
     */
    List<CategoryResponse> reorder(List<String> orderedIds);

    /**
     * Adds a main category (no parent) or a subcategory of a main category. The slug is made from the
     * name; it is placed after its ordered siblings.
     */
    CategoryResponse create(String name, String parentId, String icon);

    /**
     * Deletes a category that has no subcategories. Its products (any status) must first move to
     * another category: pass {@code moveProductsTo}, or the delete is refused while it has products.
     *
     * @return how many products were moved
     */
    int delete(String categoryId, String moveProductsTo);
}
