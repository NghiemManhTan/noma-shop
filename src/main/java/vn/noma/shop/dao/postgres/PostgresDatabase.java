package vn.noma.shop.dao.postgres;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;
import vn.noma.shop.dao.AccountDAO;
import vn.noma.shop.dao.ImportDAO;
import vn.noma.shop.dao.OrderDAO;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.dao.StockDAO;

/**
 * Bundles the 5 PostgreSQL JDBC DAO implementations and shared connection helpers.
 */
public final class PostgresDatabase {
    static final String SQLSTATE_UNIQUE_VIOLATION = "23505";

    private final String url;
    private final String user;
    private final String password;

    public final ProductDAO products;
    public final StockDAO stock;
    public final OrderDAO orders;
    public final AccountDAO accounts;
    public final ImportDAO imports;

    public PostgresDatabase(String url, String user, String password) {
        this.url = Objects.requireNonNull(url, "url");
        this.user = Objects.requireNonNull(user, "user");
        this.password = password == null ? "" : password;
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(
                    "PostgreSQL JDBC driver not found. Run with -cp \"out;lib\\*\" (or add controller/lib/postgresql-42.7.15.jar).",
                    e);
        }
        this.products = new PostgresProductDAO(this);
        this.stock = new PostgresStockDAO(this);
        this.orders = new PostgresOrderDAO(this);
        this.accounts = new PostgresAccountDAO(this);
        this.imports = new PostgresImportDAO(this);
    }

    /** Creates a PostgresDatabase from NOMA_DB_URL, NOMA_DB_USER, and NOMA_DB_PASSWORD env vars. */
    public static PostgresDatabase fromEnv() {
        String url = env("NOMA_DB_URL", "jdbc:postgresql://127.0.0.1:5432/noma_shop");
        String user = env("NOMA_DB_USER", "postgres");
        String password = env("NOMA_DB_PASSWORD", "");
        return new PostgresDatabase(url, user, password);
    }

    Connection openConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    static boolean isUniqueViolation(SQLException e) {
        return SQLSTATE_UNIQUE_VIOLATION.equals(e.getSQLState());
    }

    static void rollbackQuietly(Connection conn) {
        if (conn == null) return;
        try {
            conn.rollback();
        } catch (SQLException ignored) {
            // Preserve the primary failure.
        }
    }

    static void closeQuietly(Connection conn) {
        if (conn == null) return;
        try {
            conn.close();
        } catch (SQLException ignored) {
            // Nothing actionable on close.
        }
    }

    public String url() {
        return url;
    }

    static RuntimeException sqlError(String action, SQLException e) {
        return new IllegalStateException("Database error while " + action + ": " + e.getMessage(), e);
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
