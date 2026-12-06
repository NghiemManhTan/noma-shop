package vn.noma.shop.dao.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.noma.shop.dao.ImportDAO;
import vn.noma.shop.model.ImportRecord;

/** JDBC/PostgreSQL implementation of {@link ImportDAO}. */
public final class PostgresImportDAO implements ImportDAO {
    private static final String INSERT_IMPORT =
            "INSERT INTO imports (id, created_at, product_id, supplier, unit_cost) VALUES (?, ?, ?, ?, ?)";
    private static final String INSERT_ITEM =
            "INSERT INTO import_items (import_id, size, qty) VALUES (?, ?, ?)";
    private static final String SELECT_ALL_IMPORTS =
            "SELECT id, created_at, product_id, supplier, unit_cost FROM imports ORDER BY created_at DESC, id DESC";
    private static final String SELECT_ALL_ITEMS =
            "SELECT ii.import_id, ii.size, ii.qty "
                    + "FROM import_items ii "
                    + "JOIN imports i ON i.id = ii.import_id "
                    + "LEFT JOIN product_sizes ps ON ps.product_id = i.product_id AND ps.size = ii.size "
                    + "ORDER BY ii.import_id ASC, COALESCE(ps.sort_order, 999) ASC, ii.size ASC";
    private static final String NEXT_NUMBER = "SELECT nextval('import_seq')";

    private final PostgresDatabase db;

    public PostgresImportDAO(PostgresDatabase db) {
        this.db = db;
    }

    @Override
    public void insert(ImportRecord record) {
        Connection conn = null;
        try {
            conn = db.openConnection();
            conn.setAutoCommit(false);

            try (PreparedStatement ps = conn.prepareStatement(INSERT_IMPORT)) {
                ps.setString(1, record.id());
                ps.setTimestamp(2, Timestamp.from(record.createdAt()));
                ps.setInt(3, record.productId());
                ps.setString(4, record.supplier());
                ps.setLong(5, record.unitCost());
                ps.executeUpdate();
            }

            try (PreparedStatement ps = conn.prepareStatement(INSERT_ITEM)) {
                for (Map.Entry<String, Integer> entry : record.qty().entrySet()) {
                    ps.setString(1, record.id());
                    ps.setString(2, entry.getKey());
                    ps.setInt(3, entry.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            conn.commit();
        } catch (SQLException e) {
            PostgresDatabase.rollbackQuietly(conn);
            throw PostgresDatabase.sqlError("inserting import " + record.id(), e);
        } finally {
            PostgresDatabase.closeQuietly(conn);
        }
    }

    @Override
    public List<ImportRecord> findAll() {
        try (Connection conn = db.openConnection()) {
            Map<String, Map<String, Integer>> itemsByImport = loadAllItems(conn);
            List<ImportRecord> result = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(SELECT_ALL_IMPORTS);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString("id");
                    Map<String, Integer> qty = Collections.unmodifiableMap(
                            itemsByImport.getOrDefault(id, Map.of()));
                    result.add(new ImportRecord(
                            id,
                            rs.getTimestamp("created_at").toInstant(),
                            rs.getInt("product_id"),
                            qty,
                            rs.getString("supplier"),
                            rs.getLong("unit_cost")));
                }
            }
            return List.copyOf(result);
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("loading import history", e);
        }
    }

    @Override
    public int nextNumber() {
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(NEXT_NUMBER);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("allocating next import number", e);
        }
    }

    private static Map<String, Map<String, Integer>> loadAllItems(Connection conn) throws SQLException {
        Map<String, Map<String, Integer>> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_ALL_ITEMS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.computeIfAbsent(rs.getString("import_id"), k -> new LinkedHashMap<>())
                        .put(rs.getString("size"), rs.getInt("qty"));
            }
        }
        return map;
    }
}
