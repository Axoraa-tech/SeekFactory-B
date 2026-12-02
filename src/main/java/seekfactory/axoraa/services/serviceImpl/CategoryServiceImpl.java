package seekfactory.axoraa.services.serviceImpl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import seekfactory.axoraa.dto.Response.category.CategoryResponse;
import seekfactory.axoraa.entity.Category;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.CategoryRepository;
import seekfactory.axoraa.repository.ProductRepository;
import seekfactory.axoraa.services.services.CategoryService;

import java.util.*;

/**
 * Manages the hierarchical machinery taxonomy.
 *
 * Categories are organized in a tree:
 * - Root categories (parentId = null): "Agriculture", "Machine Tools", "Energy", etc.
 * - Subcategories: "Harvesters" under "Agriculture", "CNC Lathes" under "Machine Tools"
 *
 * The listChildren method accepts either a parent ID or a parent slug,
 * matching both frontends' CategoryRepository.listChildren(parentIdOrSlug).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final ModelMapper modelMapper;
    private final ProductRepository productRepository;

    // Taxonomy may be extended outside this process. Read the small tree on each
    // request instead of retaining a stale per-instance cache after an addition.
    @Override
    public List<CategoryResponse> listAll() {
        List<Category> categories = categoryRepository.findAll();
        return mapResponses(categories, categories);
    }

    @Override
    public List<CategoryResponse> listRoots() {
        return mapResponses(categoryRepository.findByParentIsNullOrderByNameAsc(), categoryRepository.findAll());
    }

    @Override
    public List<CategoryResponse> listChildren(String parentIdOrSlug) {
        // Resolve parent category by ID or slug
        Category parent = categoryRepository.findById(parentIdOrSlug)
                .or(() -> categoryRepository.findBySlug(parentIdOrSlug))
                .orElse(null);

        if (parent == null) {
            return List.of();
        }

        List<Category> children = categoryRepository.findByParentIdOrderByNameAsc(parent.getId());
        return mapResponses(children, categoryRepository.findAll());
    }

    @Override
    public CategoryResponse getBySlug(String slugOrId) {
        Category category = categoryRepository.findBySlug(slugOrId)
                .or(() -> categoryRepository.findById(slugOrId))
                .orElseThrow(() -> new ResourceNotFoundException("Category", "slug or id", slugOrId));
        return mapResponses(List.of(category), categoryRepository.findAll()).get(0);
    }

    @Override
    @Transactional
    public List<CategoryResponse> reorder(List<String> orderedIds) {
        if (orderedIds == null || orderedIds.isEmpty()) throw new BadRequestException("No categories to order");
        if (new HashSet<>(orderedIds).size() != orderedIds.size()) throw new BadRequestException("A category is listed twice");
        Map<String, Category> byId = new HashMap<>();
        categoryRepository.findAllById(orderedIds).forEach(c -> byId.put(c.getId(), c));
        if (byId.size() != orderedIds.size()) throw new BadRequestException("Unknown category in the order");

        String parentId = parentIdOf(byId.get(orderedIds.get(0)));
        for (Category c : byId.values()) {
            if (!Objects.equals(parentIdOf(c), parentId)) {
                throw new BadRequestException("Only categories of the same level can be ordered together");
            }
        }
        // Siblings left out of the list lose their old position, so the saved order is exactly what was sent
        List<Category> all = categoryRepository.findAll();
        for (Category c : all) {
            if (Objects.equals(parentIdOf(c), parentId) && !byId.containsKey(c.getId())) c.setDisplayOrder(null);
        }
        for (int i = 0; i < orderedIds.size(); i++) byId.get(orderedIds.get(i)).setDisplayOrder(i);
        categoryRepository.saveAll(all);
        log.info("Category order updated ({} categories under {})", orderedIds.size(), parentId == null ? "root" : parentId);
        return mapResponses(orderedIds.stream().map(byId::get).toList(), all);
    }

    private static final java.util.regex.Pattern ICON = java.util.regex.Pattern.compile("^[a-z0-9-]{1,64}$");

    @Override
    @Transactional
    public CategoryResponse create(String rawName, String parentId, String rawIcon) {
        String name = rawName == null ? "" : rawName.trim().replaceAll("\\s+", " ");
        if (name.length() < 2 || name.length() > 120) {
            throw new BadRequestException("Category name must be 2 to 120 characters");
        }
        Category parent = null;
        if (parentId != null && !parentId.isBlank()) {
            parent = categoryRepository.findById(parentId)
                    .orElseThrow(() -> new BadRequestException("Unknown parent category"));
            if (parent.getParent() != null) {
                throw new BadRequestException("Subcategories can only be added under a main category");
            }
        }
        List<Category> all = categoryRepository.findAll();
        String siblingsOf = parent == null ? null : parent.getId();
        List<Category> siblings = all.stream().filter(c -> Objects.equals(parentIdOf(c), siblingsOf)).toList();
        if (siblings.stream().anyMatch(c -> c.getName().trim().equalsIgnoreCase(name))) {
            throw new BadRequestException("\"" + name + "\" already exists here");
        }
        String icon = rawIcon != null && ICON.matcher(rawIcon.trim()).matches() ? rawIcon.trim()
                : parent != null ? parent.getIcon() : "other";
        Integer last = siblings.stream().map(Category::getDisplayOrder).filter(Objects::nonNull).max(Integer::compare).orElse(null);

        Category category = Category.builder()
                .name(name)
                .slug(uniqueSlug(slugify(name, parent != null ? "sub" : "cat"), all))
                .icon(icon)
                .parent(parent)
                .displayOrder(last == null ? null : last + 1)
                .build();
        Category saved = categoryRepository.save(category);
        log.info("Category created: {} ({}) under {}", saved.getName(), saved.getSlug(), parent == null ? "root" : parent.getName());
        List<Category> withNew = new java.util.ArrayList<>(all);
        withNew.add(saved);
        return mapResponses(List.of(saved), withNew).get(0);
    }

    @Override
    @Transactional
    public int delete(String categoryId, String moveProductsTo) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", "id", categoryId));
        long children = categoryRepository.findByParentIdOrderByNameAsc(categoryId).size();
        if (children > 0) {
            throw new BadRequestException("Delete or move its " + children + " subcategor" + (children == 1 ? "y" : "ies") + " first");
        }
        long products = productRepository.countAllInCategory(categoryId);
        int moved = 0;
        if (products > 0) {
            if (moveProductsTo == null || moveProductsTo.isBlank()) {
                throw new BadRequestException(products + " product" + (products == 1 ? " is" : "s are")
                        + " in this category. Choose a category to move " + (products == 1 ? "it" : "them") + " to.");
            }
            if (moveProductsTo.equals(categoryId)) throw new BadRequestException("Choose a different category to move the products to");
            Category target = categoryRepository.findById(moveProductsTo)
                    .orElseThrow(() -> new BadRequestException("Unknown category to move the products to"));
            moved = productRepository.moveCategory(category, target);
        }
        // manufacturer_categories rows go with it (ON DELETE CASCADE); RFQs keep their text (SET NULL)
        if (categoryRepository.deleteRow(categoryId) != 1) {
            throw new IllegalStateException("Category " + categoryId + " was not deleted");
        }
        log.info("Category deleted: {} ({}), {} products moved", category.getName(), category.getSlug(), moved);
        return moved;
    }

    /** "Laser Cutters" -> "sub-laser-cutters"; names without Latin letters get a short random part. */
    static String slugify(String name, String prefix) {
        String ascii = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("&", " and ")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (ascii.isEmpty()) ascii = java.util.UUID.randomUUID().toString().substring(0, 8);
        if (ascii.length() > 100) ascii = ascii.substring(0, 100).replaceAll("-$", "");
        return prefix + "-" + ascii;
    }

    static String uniqueSlug(String base, List<Category> all) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (Category c : all) taken.add(c.getSlug());
        if (!taken.contains(base)) return base;
        for (int i = 2; ; i++) {
            String candidate = base + "-" + i;
            if (!taken.contains(candidate)) return candidate;
        }
    }

    private static String parentIdOf(Category c) {
        return c.getParent() == null ? null : c.getParent().getId();
    }

    // ─── Private Helpers ──────────────────────────────────────

    /**
     * Count public products once in their own category and each ancestor, matching
     * buyer filtering by a category and its descendants. Never use seeded listingCount.
     * One grouped product query per response, not a query per category.
     */
    private List<CategoryResponse> mapResponses(List<Category> selected, List<Category> taxonomy) {
        Map<String, Category> byId = new HashMap<>();
        taxonomy.forEach(category -> byId.put(category.getId(), category));
        Map<String, Long> counts = new HashMap<>();
        for (ProductRepository.CategoryListingCount row : productRepository.countVisibleByCategory()) {
            String id = row.getCategoryId();
            Set<String> visited = new HashSet<>();
            while (id != null && visited.add(id)) {
                counts.merge(id, row.getListingCount(), Long::sum);
                Category category = byId.get(id);
                id = category != null && category.getParent() != null ? category.getParent().getId() : null;
            }
        }
        return selected.stream().map(category -> mapToResponse(category, counts)).toList();
    }

    private CategoryResponse mapToResponse(Category category, Map<String, Long> counts) {
        CategoryResponse response = modelMapper.map(category, CategoryResponse.class);
        // Map parent relationship to simple parentId string
        response.setParentId(category.getParent() != null ? category.getParent().getId() : null);
        response.setListingCount((int) Math.min(Integer.MAX_VALUE, counts.getOrDefault(category.getId(), 0L)));
        return response;
    }
}
