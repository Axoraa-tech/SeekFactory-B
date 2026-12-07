package seekfactory.axoraa.dto.Response.settings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * Text of the factory membership plans that manufacturers read before paying (seller hub
 * "Global Enterprise Membership Plans"): the plan cards, the comparison table and the remarks.
 * Admins edit it; prices stay in {@code manufacturer_plan_prices} and product limits in
 * {@link seekfactory.axoraa.enums.ManufacturerPlan}. When nothing is saved, the website shows its
 * built-in text.
 *
 * @param updatedAt read-only; ignored on update
 * @param updatedBy read-only display name of the last admin who saved it; ignored on update
 */
public record FactoryPlanContent(
        @NotBlank @Size(max = 200) String heading,
        @Size(max = 1000) String intro,
        @NotNull @Valid Plans plans,
        @NotNull @Size(max = 12) List<@NotNull @Valid MatrixSection> matrix,
        @NotNull @Size(max = 20) List<@NotNull @Valid Remark> remarks,
        @Size(max = 300) String footer,
        Instant updatedAt,
        String updatedBy) {

    /** One card per plan, in the order factories see them. */
    public record Plans(
            @NotNull @Valid PlanCopy basic,
            @NotNull @Valid PlanCopy premium,
            @NotNull @Valid PlanCopy vip,
            @NotNull @Valid PlanCopy strategic) {
    }

    public record PlanCopy(
            @NotBlank @Size(max = 80) String title,
            @Size(max = 80) String titleCn,
            @Size(max = 80) String badge,
            @Size(max = 80) String period,
            @Size(max = 200) String priceDetail,
            @Size(max = 200) String priceDetailCn,
            @NotNull @Size(max = 30) List<@NotBlank @Size(max = 200) String> features,
            @NotNull @Size(max = 30) List<@NotBlank @Size(max = 200) String> notIncluded) {
    }

    /** A titled group of comparison rows; each row says what every plan gets. */
    public record MatrixSection(
            @NotBlank @Size(max = 120) String category,
            @NotNull @Size(max = 60) List<@NotNull @Valid MatrixRow> items) {
    }

    /** "Yes" and "No" show as a tick and a dash; anything else shows as written. */
    public record MatrixRow(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 80) String basic,
            @Size(max = 80) String premium,
            @Size(max = 80) String vip,
            @Size(max = 80) String strategic) {
    }

    public record Remark(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 1000) String body) {
    }

    /** The same text without the audit fields, as it is stored. */
    public FactoryPlanContent withoutAudit() {
        return new FactoryPlanContent(heading, intro, plans, matrix, remarks, footer, null, null);
    }

    /** The same text stamped with when, and by whom, it was saved. */
    public FactoryPlanContent withAudit(Instant at, String by) {
        return new FactoryPlanContent(heading, intro, plans, matrix, remarks, footer, at, by);
    }
}
