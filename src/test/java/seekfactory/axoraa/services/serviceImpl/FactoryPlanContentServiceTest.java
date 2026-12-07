package seekfactory.axoraa.services.serviceImpl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import seekfactory.axoraa.dto.Response.settings.FactoryPlanContent;
import seekfactory.axoraa.dto.Response.settings.FactoryPlanContent.*;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FactoryPlanContentServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final FactoryPlanContentService service = new FactoryPlanContentService(jdbc);
    private static final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private static PlanCopy plan(String title) {
        return new PlanCopy(title, "中文", "Badge", "/ Year", "Detail", "说明", List.of("Point one"), List.of("Not this"));
    }

    private static FactoryPlanContent sample() {
        return new FactoryPlanContent("Plans", "Intro",
                new Plans(plan("Basic"), plan("Premium"), plan("VIP"), plan("Strategic")),
                List.of(new MatrixSection("Display", List.of(new MatrixRow("Logo", "Yes", "Yes", "Yes", "Priority")))),
                List.of(new Remark("Fees", "Non-refundable")), "Footer",
                Instant.parse("2020-01-01T00:00:00Z"), "Someone");
    }

    @SuppressWarnings("unchecked")
    private void stored(String json) throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(FactoryPlanContentService.KEY))).thenAnswer(inv -> {
            ResultSet rs = mock(ResultSet.class);
            when(rs.getString("value")).thenReturn(json);
            when(rs.getTimestamp("updated_at")).thenReturn(Timestamp.from(Instant.parse("2026-12-01T10:00:00Z")));
            when(rs.getString("updated_by_name")).thenReturn("Admin One");
            List<Object> out = new ArrayList<>();
            out.add(((RowMapper<Object>) inv.getArgument(1)).mapRow(rs, 0));
            return out;
        });
    }

    @Test
    void savesTheTextWithoutTheAuditFields() throws Exception {
        stored(mapper.writeValueAsString(sample().withoutAudit()));
        FactoryPlanContent saved = service.save(sample(), "admin-1");

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(contains("platform_settings"), eq(FactoryPlanContentService.KEY), json.capture(), eq("admin-1"));
        assertThat(json.getValue()).contains("\"Point one\"").doesNotContain("Someone").doesNotContain("2020-01-01");
        // The stored row's own audit info comes back
        assertThat(saved.updatedBy()).isEqualTo("Admin One");
        assertThat(saved.plans().vip().title()).isEqualTo("VIP");
    }

    @Test
    void readsTheSavedText() throws Exception {
        stored(mapper.writeValueAsString(sample().withoutAudit()));
        FactoryPlanContent content = service.get().orElseThrow();
        assertThat(content.matrix().get(0).items().get(0).strategic()).isEqualTo("Priority");
        assertThat(content.remarks()).extracting(Remark::title).containsExactly("Fees");
        assertThat(content.updatedAt()).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void nothingSavedMeansTheBuiltInText() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(FactoryPlanContentService.KEY))).thenReturn(Collections.emptyList());
        assertThat(service.get()).isEmpty();
    }

    @Test
    void anUnreadableRowFallsBackToTheBuiltInText() throws Exception {
        stored("{\"plans\": 42}");
        assertThat(service.get()).isEmpty();
    }

    @Test
    void resetRemovesTheRow() {
        service.reset("admin-1");
        verify(jdbc).update(contains("DELETE FROM platform_settings"), eq(FactoryPlanContentService.KEY));
    }

    @Test
    void limitsWhatCanBeSaved() {
        assertThat(validator.validate(sample())).isEmpty();

        List<String> tooMany = Collections.nCopies(31, "Point");
        FactoryPlanContent bad = new FactoryPlanContent("", "Intro",
                new Plans(plan("Basic"), plan("Premium"), plan("VIP"),
                        new PlanCopy("Strategic", null, null, null, null, null, tooMany, List.of(""))),
                List.of(new MatrixSection("Display", List.of(new MatrixRow("", null, null, null, "x".repeat(81))))),
                List.of(), null, null, null);
        assertThat(validator.validate(bad)).extracting(v -> v.getPropertyPath().toString())
                .contains("heading", "plans.strategic.features", "matrix[0].items[0].name",
                        "matrix[0].items[0].strategic")
                .anyMatch(p -> p.startsWith("plans.strategic.notIncluded"));
    }
}
