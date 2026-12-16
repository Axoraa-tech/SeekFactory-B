package seekfactory.axoraa;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/** Disposable local PostgreSQL only; never loads Spring or environment database credentials. */
class ManufacturerPlanSettingsMigrationTest {

    private static String value(Statement sql, String query) throws SQLException {
        try (var row = sql.executeQuery(query)) {
            assertTrue(row.next());
            return row.getString(1);
        }
    }

    private static void run(Statement sql, String migration) throws Exception {
        try (var resource = ManufacturerPlanSettingsMigrationTest.class.getClassLoader()
                .getResourceAsStream("db/migration/" + migration)) {
            assertNotNull(resource);
            sql.execute(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test void plansGetEditableLimitsAndBasicGetsItsFee() throws Exception {
        try (var pg = EmbeddedPostgres.builder().setPort(0)
                .setServerConfig("listen_addresses", "127.0.0.1")
                .setServerConfig("unix_socket_directories", "").start();
             var db = pg.getPostgresDatabase().getConnection();
             var sql = db.createStatement()) {
            run(sql, "V39__manufacturer_plan_prices.sql");
            sql.execute("UPDATE manufacturer_plan_prices SET price_usd = 1500 WHERE code = 'PREMIUM'");

            run(sql, "V41__manufacturer_plan_settings.sql");

            // Basic's yearly fee (was hard-coded on the card) with 500 free places; admin prices kept
            assertEquals("300.00", value(sql, "SELECT price_usd FROM manufacturer_plan_prices WHERE code = 'BASIC'"));
            assertEquals("500", value(sql, "SELECT free_slots FROM manufacturer_plan_prices WHERE code = 'BASIC'"));
            assertEquals("1500.00", value(sql, "SELECT price_usd FROM manufacturer_plan_prices WHERE code = 'PREMIUM'"));
            // Limits start empty: the built-in values apply until an admin saves
            assertNull(value(sql, "SELECT product_limit FROM manufacturer_plan_prices WHERE code = 'BASIC'"));
            assertNull(value(sql, "SELECT video_limit FROM manufacturer_plan_prices WHERE code = 'VIP'"));

            sql.execute("UPDATE manufacturer_plan_prices SET product_limit = 5, video_limit = 4 WHERE code = 'BASIC'");
            assertThrows(SQLException.class, () ->
                    sql.execute("UPDATE manufacturer_plan_prices SET product_limit = 0 WHERE code = 'BASIC'"));
            assertThrows(SQLException.class, () ->
                    sql.execute("UPDATE manufacturer_plan_prices SET video_limit = 1001 WHERE code = 'BASIC'"));
            assertThrows(SQLException.class, () ->
                    sql.execute("UPDATE manufacturer_plan_prices SET free_slots = -1 WHERE code = 'BASIC'"));
        }
    }

    @Test void anAdminSetBasicPriceIsNotOverwritten() throws Exception {
        try (var pg = EmbeddedPostgres.builder().setPort(0)
                .setServerConfig("listen_addresses", "127.0.0.1")
                .setServerConfig("unix_socket_directories", "").start();
             var db = pg.getPostgresDatabase().getConnection();
             var sql = db.createStatement()) {
            run(sql, "V39__manufacturer_plan_prices.sql");
            sql.execute("UPDATE manufacturer_plan_prices SET price_usd = 250 WHERE code = 'BASIC'");
            run(sql, "V41__manufacturer_plan_settings.sql");
            assertEquals("250.00", value(sql, "SELECT price_usd FROM manufacturer_plan_prices WHERE code = 'BASIC'"));
        }
    }
}
