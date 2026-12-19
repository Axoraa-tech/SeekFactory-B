package seekfactory.axoraa;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/** Disposable local PostgreSQL only; never loads Spring or environment database credentials. */
class ReportsAndBlocksMigrationTest {

    @Test void reportsDedupeWhileOpenAndBlocksArePairsOfDifferentUsers() throws Exception {
        try (var pg = EmbeddedPostgres.builder().setPort(0)
                .setServerConfig("listen_addresses", "127.0.0.1")
                .setServerConfig("unix_socket_directories", "").start();
             var db = pg.getPostgresDatabase().getConnection();
             var sql = db.createStatement()) {
            sql.execute("CREATE TABLE users (id varchar(64) PRIMARY KEY, name text)");
            sql.execute("INSERT INTO users VALUES ('a', 'A'), ('b', 'B')");

            try (var resource = getClass().getClassLoader()
                    .getResourceAsStream("db/migration/V42__reports_and_blocks.sql")) {
                assertNotNull(resource);
                sql.execute(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
            }

            sql.execute("INSERT INTO content_reports (id, reporter_id, target_type, target_id, reported_user_id, reason)"
                    + " VALUES ('r1', 'a', 'COMMENT', 'c1', 'b', 'SPAM')");
            try (var row = sql.executeQuery("SELECT status, action FROM content_reports WHERE id='r1'")) {
                assertTrue(row.next());
                assertEquals("OPEN", row.getString(1));
                assertEquals("NONE", row.getString(2));
            }
            // One open report per reporter and target; another once it was handled
            assertThrows(SQLException.class, () -> sql.execute("INSERT INTO content_reports"
                    + " (id, reporter_id, target_type, target_id, reason) VALUES ('r2', 'a', 'COMMENT', 'c1', 'SCAM')"));
            sql.execute("UPDATE content_reports SET status='RESOLVED', action='CONTENT_REMOVED' WHERE id='r1'");
            sql.execute("INSERT INTO content_reports (id, reporter_id, target_type, target_id, reason)"
                    + " VALUES ('r3', 'a', 'COMMENT', 'c1', 'SCAM')");
            assertThrows(SQLException.class, () -> sql.execute("INSERT INTO content_reports"
                    + " (id, reporter_id, target_type, target_id, reason) VALUES ('r4', 'a', 'POST', 'x', 'SPAM')"));
            assertThrows(SQLException.class, () -> sql.execute("INSERT INTO content_reports"
                    + " (id, reporter_id, target_type, target_id, reason) VALUES ('r5', 'a', 'USER', 'b', 'BORING')"));

            sql.execute("INSERT INTO user_blocks (id, blocker_id, blocked_id) VALUES ('k1', 'a', 'b')");
            sql.execute("INSERT INTO user_blocks (id, blocker_id, blocked_id) VALUES ('k2', 'b', 'a')"); // one-way each
            assertThrows(SQLException.class, () -> sql.execute(
                    "INSERT INTO user_blocks (id, blocker_id, blocked_id) VALUES ('k3', 'a', 'b')"));
            assertThrows(SQLException.class, () -> sql.execute(
                    "INSERT INTO user_blocks (id, blocker_id, blocked_id) VALUES ('k4', 'a', 'a')"));

            // Deleting the reported user keeps the report; deleting a user drops their blocks
            sql.execute("DELETE FROM users WHERE id='b'");
            try (var row = sql.executeQuery("SELECT count(*) FROM content_reports WHERE reported_user_id IS NULL")) {
                assertTrue(row.next());
                assertEquals(2, row.getInt(1));
            }
            try (var row = sql.executeQuery("SELECT count(*) FROM user_blocks")) {
                assertTrue(row.next());
                assertEquals(0, row.getInt(1));
            }
            try (var row = sql.executeQuery("SELECT relrowsecurity FROM pg_class WHERE relname='content_reports'")) {
                assertTrue(row.next());
                assertTrue(row.getBoolean(1));
            }
        }
    }
}
