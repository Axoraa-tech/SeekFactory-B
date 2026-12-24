package seekfactory.axoraa;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/** Disposable local PostgreSQL only; never loads Spring or environment database credentials. */
class BuyerPlanBillingPeriodMigrationTest {

    @Test void existingPlansBecomeOneTimeAndKeepTheirNameAndPrice() throws Exception {
        try (var pg = EmbeddedPostgres.builder().setPort(0)
                .setServerConfig("listen_addresses", "127.0.0.1")
                .setServerConfig("unix_socket_directories", "").start();
             var db = pg.getPostgresDatabase().getConnection();
             var sql = db.createStatement()) {
            sql.execute("CREATE TABLE buyer_plans (code varchar(32) PRIMARY KEY, name varchar(100) NOT NULL,"
                    + " price_inr numeric(10,2) NOT NULL, price_cny numeric(10,2) NOT NULL)");
            sql.execute("INSERT INTO buyer_plans VALUES ('FREE','Free',0,0), ('PRO','Gold Buyer',1000,70)");

            try (var resource = getClass().getClassLoader()
                    .getResourceAsStream("db/migration/V43__buyer_plan_billing_period.sql")) {
                assertNotNull(resource);
                sql.execute(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
            }

            try (var rows = sql.executeQuery("SELECT count(*) FROM buyer_plans WHERE billing_period = 'ONE_TIME'")) {
                assertTrue(rows.next());
                assertEquals(2, rows.getInt(1));
            }
            try (var rows = sql.executeQuery("SELECT name, price_inr FROM buyer_plans WHERE code = 'PRO'")) {
                assertTrue(rows.next());
                assertEquals("Gold Buyer", rows.getString(1));
                assertEquals("1000.00", rows.getString(2));
            }
            sql.execute("UPDATE buyer_plans SET billing_period = 'MONTHLY' WHERE code = 'PRO'");
            assertThrows(SQLException.class, () ->
                    sql.execute("UPDATE buyer_plans SET billing_period = 'WEEKLY' WHERE code = 'PRO'"));
        }
    }
}
