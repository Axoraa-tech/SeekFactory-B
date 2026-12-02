package seekfactory.axoraa.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import seekfactory.axoraa.dto.Response.category.CategoryResponse;
import seekfactory.axoraa.dto.Response.common.ApiResponse;
import seekfactory.axoraa.services.services.CategoryService;

import java.util.List;

/** Admin control over how categories are presented to buyers. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/categories")
@Tag(name = "Admin categories")
public class AdminCategoryController {

    private final CategoryService categoryService;

    public record CategoryOrderRequest(List<String> ids) {}

    /** A new main category (no parentId) or a subcategory of a main category. */
    public record CategoryCreateRequest(String name, String parentId, String icon) {}

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Operation(summary = "Add a main category, or a subcategory under a main category")
    public ResponseEntity<ApiResponse<CategoryResponse>> create(@RequestBody CategoryCreateRequest request) {
        CategoryResponse created = categoryService.create(request.name(), request.parentId(), request.icon());
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(ApiResponse.of(created, "Category added"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Operation(summary = "Delete a category without subcategories; its products move to moveProductsTo")
    public ResponseEntity<ApiResponse<java.util.Map<String, Integer>>> delete(
            @PathVariable String id,
            @RequestParam(value = "moveProductsTo", required = false) String moveProductsTo) {
        int moved = categoryService.delete(id, moveProductsTo);
        return ResponseEntity.ok(ApiResponse.of(java.util.Map.of("movedProducts", moved), "Category deleted"));
    }

    @PutMapping("/order")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Operation(summary = "Set the display order of sibling categories (first id is shown first)")
    public ResponseEntity<ApiResponse<List<CategoryResponse>>> reorder(@RequestBody CategoryOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.of(categoryService.reorder(request.ids()), "Category order saved"));
    }
}
