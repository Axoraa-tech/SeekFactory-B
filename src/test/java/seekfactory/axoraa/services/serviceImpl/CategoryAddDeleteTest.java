package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import seekfactory.axoraa.dto.Response.category.CategoryResponse;
import seekfactory.axoraa.entity.Category;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.repository.CategoryRepository;
import seekfactory.axoraa.repository.ProductRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Admin adds and deletes categories; products are never left without a category. */
class CategoryAddDeleteTest {
    private CategoryRepository categories;
    private ProductRepository products;
    private CategoryServiceImpl service;
    private Category machineTools;
    private Category laserCutters;
    private final List<Category> all = new ArrayList<>();

    private static Category cat(String id, String slug, String name, Category parent, Integer order) {
        Category c = Category.builder().slug(slug).name(name).icon("tool").parent(parent).displayOrder(order).build();
        c.setId(id);
        return c;
    }

    @BeforeEach
    void setUp() {
        categories = mock(CategoryRepository.class);
        products = mock(ProductRepository.class);
        service = new CategoryServiceImpl(categories, new ModelMapper(), products);
        machineTools = cat("mt", "cat-machine-tools", "Machine Tools", null, 0);
        laserCutters = cat("lc", "sub-laser-cutters", "Laser Cutters", machineTools, 3);
        all.addAll(List.of(machineTools, laserCutters, cat("ag", "cat-agriculture", "Agriculture", null, 1)));
        when(categories.findAll()).thenReturn(all);
        when(categories.findById("mt")).thenReturn(Optional.of(machineTools));
        when(categories.findById("lc")).thenReturn(Optional.of(laserCutters));
        when(categories.save(any())).thenAnswer(inv -> {
            Category c = inv.getArgument(0);
            c.setId("new-id");
            return c;
        });
    }

    @Test
    void addsAMainCategoryAfterTheOrderedOnes() {
        CategoryResponse created = service.create("  Packaging   Machinery ", null, null);
        assertThat(created.getName()).isEqualTo("Packaging Machinery");
        assertThat(created.getSlug()).isEqualTo("cat-packaging-machinery");
        assertThat(created.getParentId()).isNull();
        assertThat(created.getIcon()).isEqualTo("other");
        assertThat(created.getDisplayOrder()).isEqualTo(2);
    }

    @Test
    void addsASubcategoryWithTheParentsIconAndAFreeSlug() {
        all.add(cat("x", "sub-fiber-lasers", "Old", null, null));
        CategoryResponse created = service.create("Fiber Lasers", "mt", null);
        assertThat(created.getParentId()).isEqualTo("mt");
        assertThat(created.getIcon()).isEqualTo("tool");
        assertThat(created.getSlug()).isEqualTo("sub-fiber-lasers-2");
        assertThat(created.getDisplayOrder()).isEqualTo(4);
    }

    @Test
    void refusesBadNamesDuplicatesAndThirdLevels() {
        assertThatThrownBy(() -> service.create(" x ", null, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create("laser cutters", "mt", null)).hasMessageContaining("already exists");
        assertThatThrownBy(() -> service.create("Tiny Lasers", "lc", null)).hasMessageContaining("main category");
        verify(categories, never()).save(any());
    }

    @Test
    void namesWithoutLatinLettersStillGetASlug() {
        assertThat(CategoryServiceImpl.slugify("包装机械", "cat")).matches("cat-[0-9a-f]{8}");
        assertThat(CategoryServiceImpl.slugify("Café & Bakery", "sub")).isEqualTo("sub-cafe-and-bakery");
    }

    @Test
    void deletesAnEmptyCategory() {
        when(products.countAllInCategory("lc")).thenReturn(0L);
        when(categories.deleteRow("lc")).thenReturn(1);
        assertThat(service.delete("lc", null)).isZero();
        verify(categories).deleteRow("lc");
    }

    @Test
    void refusesToOrphanProductsOrSubcategories() {
        when(products.countAllInCategory("lc")).thenReturn(3L);
        assertThatThrownBy(() -> service.delete("lc", null)).hasMessageContaining("3 products are in this category");
        assertThatThrownBy(() -> service.delete("lc", "lc")).hasMessageContaining("different category");
        when(categories.findByParentIdOrderByNameAsc("mt")).thenReturn(List.of(laserCutters));
        assertThatThrownBy(() -> service.delete("mt", null)).hasMessageContaining("1 subcategory first");
        verify(categories, never()).deleteRow(any());
    }

    @Test
    void movesProductsThenDeletes() {
        Category saws = cat("saws", "sub-saws", "Saws", machineTools, null);
        when(categories.findById("saws")).thenReturn(Optional.of(saws));
        when(products.countAllInCategory("lc")).thenReturn(3L);
        when(products.moveCategory(laserCutters, saws)).thenReturn(3);
        when(categories.deleteRow("lc")).thenReturn(1);
        assertThat(service.delete("lc", "saws")).isEqualTo(3);
        verify(categories).deleteRow("lc");
    }
}
