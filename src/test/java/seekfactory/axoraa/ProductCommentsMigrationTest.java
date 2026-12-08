package seekfactory.axoraa;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/** Disposable local PostgreSQL only; never loads Spring or environment database credentials. */
class ProductCommentsMigrationTest {

    private static int count(Statement sql, String query) throws SQLException {
        try (var row = sql.executeQuery(query)) {
            assertTrue(row.next());
            return row.getInt(1);
        }
    }

    @Test void commentsBelongToExactlyOneSeekOrProduct() throws Exception {
        try (var pg = EmbeddedPostgres.builder().setPort(0)
                .setServerConfig("listen_addresses", "127.0.0.1")
                .setServerConfig("unix_socket_directories", "").start();
             var db = pg.getPostgresDatabase().getConnection();
             var sql = db.createStatement()) {
            // The parts of V1 the migration touches
            sql.execute("CREATE TABLE reels (id varchar(64) PRIMARY KEY)");
            sql.execute("CREATE TABLE products (id varchar(64) PRIMARY KEY)");
            sql.execute("CREATE TABLE comments (id varchar(64) PRIMARY KEY,"
                    + " reel_id varchar(64) NOT NULL REFERENCES reels(id) ON DELETE CASCADE,"
                    + " parent_id varchar(64) REFERENCES comments(id) ON DELETE CASCADE, content text NOT NULL)");
            sql.execute("INSERT INTO reels VALUES ('r1')");
            sql.execute("INSERT INTO products VALUES ('p1'), ('p2')");
            sql.execute("INSERT INTO comments (id, reel_id, content) VALUES ('old', 'r1', 'Existing seek comment')");

            try (var resource = getClass().getClassLoader()
                    .getResourceAsStream("db/migration/V40__product_comments.sql")) {
                assertNotNull(resource);
                sql.execute(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
            }

            // Existing seek comments are kept as they are
            assertEquals(1, count(sql, "SELECT count(*) FROM comments WHERE reel_id = 'r1' AND product_id IS NULL"));

            sql.execute("INSERT INTO comments (id, product_id, content) VALUES ('pc', 'p1', 'Lead time?')");
            sql.execute("INSERT INTO comments (id, product_id, parent_id, content) VALUES ('pr', 'p1', 'pc', '3 weeks')");
            assertEquals(2, count(sql, "SELECT count(*) FROM comments WHERE product_id = 'p1'"));

            // Neither, or both, is refused
            assertThrows(SQLException.class, () ->
                    sql.execute("INSERT INTO comments (id, content) VALUES ('none', 'x')"));
            assertThrows(SQLException.class, () ->
                    sql.execute("INSERT INTO comments (id, reel_id, product_id, content) VALUES ('both', 'r1', 'p2', 'x')"));

            // Removing a product removes its comments only
            sql.execute("DELETE FROM products WHERE id = 'p1'");
            assertEquals(0, count(sql, "SELECT count(*) FROM comments WHERE product_id IS NOT NULL"));
            assertEquals(1, count(sql, "SELECT count(*) FROM comments"));
        }
    }
}
