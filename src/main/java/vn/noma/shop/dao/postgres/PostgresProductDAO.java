package vn.noma.shop.dao.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.model.Color;
import vn.noma.shop.model.Product;

/** JDBC/PostgreSQL implementation of {@link ProductDAO}. */
public final class PostgresProductDAO implements ProductDAO {
    private static final String SELECT_ALL_PRODUCTS =
            "SELECT id, name, category, price, old_price, color, description, is_new FROM products ORDER BY id ASC";
    private static final String SELECT_PRODUCT_BY_ID =
            "SELECT id, name, category, price, old_price, color, description, is_new FROM products WHERE id = ?";
    private static final String SELECT_ALL_COLORS =
            "SELECT product_id, name, hex FROM product_colors ORDER BY product_id ASC, sort_order ASC, name ASC";
    private static final String SELECT_COLORS_BY_PRODUCT =
            "SELECT name, hex FROM product_colors WHERE product_id = ? ORDER BY sort_order ASC, name ASC";
    private static final String SELECT_ALL_SIZES =
            "SELECT product_id, size FROM product_sizes ORDER BY product_id ASC, sort_order ASC, size ASC";
    private static final String SELECT_SIZES_BY_PRODUCT =
            "SELECT size FROM product_sizes WHERE product_id = ? ORDER BY sort_order ASC, size ASC";

    private final PostgresDatabase db;

    public PostgresProductDAO(PostgresDatabase db) {
        this.db = db;
    }

    @Override
    public List<Product> findAll() {
        try (Connection conn = db.openConnection()) {
            Map<Integer, List<Color>> colorsByProduct = loadAllColors(conn);
            Map<Integer, List<String>> sizesByProduct = loadAllSizes(conn);
            List<Product> result = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(SELECT_ALL_PRODUCTS);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("id");
                    result.add(mapProduct(
                            rs,
                            colorsByProduct.getOrDefault(id, List.of()),
                            sizesByProduct.getOrDefault(id, List.of())));
                }
            }
            return List.copyOf(result);
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("loading products", e);
        }
    }

    @Override
    public Optional<Product> findById(int id) {
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_PRODUCT_BY_ID)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                List<Color> colors = loadColorsForProduct(conn, id);
                List<String> sizes = loadSizesForProduct(conn, id);
                return Optional.of(mapProduct(rs, colors, sizes));
            }
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("finding product " + id, e);
        }
    }

    private static Map<Integer, List<Color>> loadAllColors(Connection conn) throws SQLException {
        Map<Integer, List<Color>> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_ALL_COLORS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int productId = rs.getInt("product_id");
                map.computeIfAbsent(productId, k -> new ArrayList<>())
                        .add(new Color(rs.getString("name"), rs.getString("hex")));
            }
        }
        return map;
    }

    private static Map<Integer, List<String>> loadAllSizes(Connection conn) throws SQLException {
        Map<Integer, List<String>> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_ALL_SIZES);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int productId = rs.getInt("product_id");
                map.computeIfAbsent(productId, k -> new ArrayList<>())
                        .add(rs.getString("size"));
            }
        }
        return map;
    }

    private static List<Color> loadColorsForProduct(Connection conn, int productId) throws SQLException {
        List<Color> colors = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_COLORS_BY_PRODUCT)) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    colors.add(new Color(rs.getString("name"), rs.getString("hex")));
                }
            }
        }
        return colors;
    }

    private static List<String> loadSizesForProduct(Connection conn, int productId) throws SQLException {
        List<String> sizes = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_SIZES_BY_PRODUCT)) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sizes.add(rs.getString("size"));
                }
            }
        }
        return sizes;
    }

    private static Product mapProduct(ResultSet rs, List<Color> colors, List<String> sizes) throws SQLException {
        long rawOld = rs.getLong("old_price");
        Long oldPrice = rs.wasNull() ? null : rawOld;
        return new Product(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getLong("price"),
                oldPrice,
                rs.getString("color"),
                List.copyOf(colors),
                List.copyOf(sizes),
                rs.getString("description"),
                rs.getBoolean("is_new"));
    }
}
