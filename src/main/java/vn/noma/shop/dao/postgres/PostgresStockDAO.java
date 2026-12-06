package vn.noma.shop.dao.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import vn.noma.shop.dao.StockDAO;
import vn.noma.shop.model.StockChange;

/**
 * JDBC/PostgreSQL implementation of {@link StockDAO}.
 * Deducts and adds stock atomically within a transaction, locking rows in deterministic order to avoid deadlocks.
 */
public final class PostgresStockDAO implements StockDAO {
    private record Key(int productId, String size) implements Comparable<Key> {
        private static final Comparator<Key> ORDER =
                Comparator.comparingInt(Key::productId).thenComparing(Key::size);

        @Override
        public int compareTo(Key other) {
            return ORDER.compare(this, other);
        }
    }

    private static final String SELECT_ALL =
            "SELECT product_id, size, qty FROM stock ORDER BY product_id ASC, size ASC";
    private static final String SELECT_BY_PRODUCT =
            "SELECT size, qty FROM stock WHERE product_id = ? ORDER BY size ASC";
    private static final String DEDUCT_ONE =
            "UPDATE stock SET qty = qty - ? WHERE product_id = ? AND size = ? AND qty >= ?";
    private static final String ADD_UPSERT =
            "INSERT INTO stock (product_id, size, qty) VALUES (?, ?, ?) "
                    + "ON CONFLICT (product_id, size) DO UPDATE SET qty = stock.qty + EXCLUDED.qty";

    private final PostgresDatabase db;

    public PostgresStockDAO(PostgresDatabase db) {
        this.db = db;
    }

    @Override
    public Map<Integer, Map<String, Integer>> findAll() {
        Map<Integer, Map<String, Integer>> result = new LinkedHashMap<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.computeIfAbsent(rs.getInt("product_id"), k -> new LinkedHashMap<>())
                        .put(rs.getString("size"), rs.getInt("qty"));
            }
            return result;
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("loading stock", e);
        }
    }

    @Override
    public Map<String, Integer> findByProduct(int productId) {
        Map<String, Integer> result = new LinkedHashMap<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_PRODUCT)) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.put(rs.getString("size"), rs.getInt("qty"));
                }
            }
            return result;
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("loading stock for product " + productId, e);
        }
    }

    @Override
    public boolean deductAll(List<StockChange> changes) {
        if (changes == null || changes.isEmpty()) return true;
        Map<Key, Integer> merged = mergeAndSort(changes);
        Connection conn = null;
        try {
            conn = db.openConnection();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(DEDUCT_ONE)) {
                for (Map.Entry<Key, Integer> entry : merged.entrySet()) {
                    int qty = entry.getValue();
                    ps.setInt(1, qty);
                    ps.setInt(2, entry.getKey().productId());
                    ps.setString(3, entry.getKey().size());
                    ps.setInt(4, qty);
                    if (ps.executeUpdate() != 1) {
                        conn.rollback();
                        return false;
                    }
                }
            }
            conn.commit();
            return true;
        } catch (SQLException e) {
            PostgresDatabase.rollbackQuietly(conn);
            throw PostgresDatabase.sqlError("deducting stock", e);
        } finally {
            PostgresDatabase.closeQuietly(conn);
        }
    }

    @Override
    public void addAll(List<StockChange> changes) {
        if (changes == null || changes.isEmpty()) return;
        Map<Key, Integer> merged = mergeAndSort(changes);
        Connection conn = null;
        try {
            conn = db.openConnection();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(ADD_UPSERT)) {
                for (Map.Entry<Key, Integer> entry : merged.entrySet()) {
                    ps.setInt(1, entry.getKey().productId());
                    ps.setString(2, entry.getKey().size());
                    ps.setInt(3, entry.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            conn.commit();
        } catch (SQLException e) {
            PostgresDatabase.rollbackQuietly(conn);
            throw PostgresDatabase.sqlError("adding stock", e);
        } finally {
            PostgresDatabase.closeQuietly(conn);
        }
    }

    private static Map<Key, Integer> mergeAndSort(List<StockChange> changes) {
        Map<Key, Integer> merged = new TreeMap<>();
        for (StockChange c : changes) {
            if (c.qty() <= 0) {
                throw new IllegalArgumentException("Stock change must be positive");
            }
            merged.merge(new Key(c.productId(), c.size()), c.qty(), Integer::sum);
        }
        return merged;
    }
}
