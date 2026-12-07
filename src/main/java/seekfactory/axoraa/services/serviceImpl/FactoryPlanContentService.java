package seekfactory.axoraa.services.serviceImpl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import seekfactory.axoraa.dto.Response.settings.FactoryPlanContent;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/**
 * The factory membership plan text admins edit (plan cards, comparison table, remarks), kept as
 * one JSON row in {@code platform_settings}. Nothing saved, or a row that no longer reads,
 * means the website shows its built-in text.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FactoryPlanContentService {

    static final String KEY = "factory_plan_content";

    private final JdbcTemplate jdbcTemplate;
    // Like the other JSON readers here: the app does not publish an ObjectMapper bean
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    /** The saved text with who saved it and when; empty when the built-in text applies. */
    public Optional<FactoryPlanContent> get() {
        List<FactoryPlanContent> rows = jdbcTemplate.query("""
                SELECT s.value::text AS value, s.updated_at, u.name AS updated_by_name
                FROM platform_settings s LEFT JOIN users u ON u.id = s.updated_by
                WHERE s.key = ?
                """, (rs, i) -> {
            Timestamp at = rs.getTimestamp("updated_at");
            FactoryPlanContent content = read(rs.getString("value"));
            return content == null ? null
                    : content.withAudit(at == null ? null : at.toInstant(), rs.getString("updated_by_name"));
        }, KEY);
        return rows.stream().filter(java.util.Objects::nonNull).findFirst();
    }

    /** Replaces the whole text; the audit fields in the request are ignored. */
    public FactoryPlanContent save(FactoryPlanContent content, String adminId) {
        String json;
        try {
            json = objectMapper.writeValueAsString(content.withoutAudit());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the plan text", e);
        }
        jdbcTemplate.update("""
                INSERT INTO platform_settings (key, value, updated_by, updated_at)
                VALUES (?, ?::jsonb, ?, now())
                ON CONFLICT (key) DO UPDATE
                  SET value = EXCLUDED.value, updated_by = EXCLUDED.updated_by, updated_at = now()
                """, KEY, json, adminId);
        log.info("Admin {} saved the factory plan text", adminId);
        return get().orElseGet(() -> content.withoutAudit());
    }

    /** Back to the website's built-in text. */
    public void reset(String adminId) {
        jdbcTemplate.update("DELETE FROM platform_settings WHERE key = ?", KEY);
        log.info("Admin {} reset the factory plan text to the built-in text", adminId);
    }

    private FactoryPlanContent read(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, FactoryPlanContent.class);
        } catch (JsonProcessingException e) {
            // A row written by another version that no longer fits: show the built-in text
            log.warn("Stored factory plan text could not be read; using the built-in text: {}", e.getOriginalMessage());
            return null;
        }
    }
}
