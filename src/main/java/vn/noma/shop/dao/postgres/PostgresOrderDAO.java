package vn.noma.shop.dao.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.dao.OrderDAO;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderItem;
import vn.noma.shop.model.OrderStatus;
import vn.noma.shop.model.Shipping;

/** JDBC/PostgreSQL implementation of {@link OrderDAO}. */
public final class PostgresOrderDAO implements OrderDAO {
    private static final String ORDER_COLUMNS =
            "id, request_id, created_at, total, pay, status, customer_name, customer_email, "
                    + "ship_name, ship_phone, ship_email, ship_address, ship_district, ship_city";

    private static final String INSERT_ORDER =
            "INSERT INTO orders (" + ORDER_COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String INSERT_ITEM =
            "INSERT INTO order_items (order_id, product_id, product_name, unit_price, size, color, qty) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String SELECT_BY_ID =
            "SELECT " + ORDER_COLUMNS + " FROM orders WHERE id = ?";
    private static final String SELECT_BY_REQUEST_ID =
            "SELECT " + ORDER_COLUMNS + " FROM orders WHERE request_id = ?";
    private static final String SELECT_ALL =
            "SELECT " + ORDER_COLUMNS + " FROM orders ORDER BY created_at DESC, id DESC";
    private static final String SELECT_BY_CUSTOMER =
            "SELECT " + ORDER_COLUMNS + " FROM orders WHERE customer_email = ? ORDER BY created_at DESC, id DESC";
    private static final String SELECT_ITEMS_BY_ORDER =
            "SELECT product_id, product_name, unit_price, size, color, qty FROM order_items WHERE order_id = ? ORDER BY id ASC";
    private static final String SELECT_ALL_ITEMS =
            "SELECT order_id, product_id, product_name, unit_price, size, color, qty FROM order_items ORDER BY id ASC";
    private static final String SELECT_ITEMS_BY_CUSTOMER =
            "SELECT oi.order_id, oi.product_id, oi.product_name, oi.unit_price, oi.size, oi.color, oi.qty "
                    + "FROM order_items oi JOIN orders o ON o.id = oi.order_id "
                    + "WHERE o.customer_email = ? ORDER BY oi.id ASC";
    private static final String UPDATE_STATUS =
            "UPDATE orders SET status = ? WHERE id = ? AND status = ?";

    private final PostgresDatabase db;

    public PostgresOrderDAO(PostgresDatabase db) {
        this.db = db;
    }

    @Override
    public void insert(Order order) {
        Connection conn = null;
        try {
            conn = db.openConnection();
            conn.setAutoCommit(false);

            try (PreparedStatement ps = conn.prepareStatement(INSERT_ORDER)) {
                Shipping ship = order.shipping();
                ps.setString(1, order.id());
                ps.setString(2, order.requestId());
                ps.setTimestamp(3, Timestamp.from(order.createdAt()));
                ps.setLong(4, order.total());
                ps.setString(5, order.pay());
                ps.setString(6, order.status().code());
                ps.setString(7, order.customerName());
                ps.setString(8, order.customerEmail());
                ps.setString(9, ship.name());
                ps.setString(10, ship.phone());
                ps.setString(11, ship.email() == null ? "" : ship.email());
                ps.setString(12, ship.address());
                ps.setString(13, ship.district());
                ps.setString(14, ship.city());
                ps.executeUpdate();
            }

            try (PreparedStatement ps = conn.prepareStatement(INSERT_ITEM)) {
                for (OrderItem item : order.items()) {
                    ps.setString(1, order.id());
                    ps.setInt(2, item.productId());
                    ps.setString(3, item.productName());
                    ps.setLong(4, item.unitPrice());
                    ps.setString(5, item.size());
                    ps.setString(6, item.color());
                    ps.setInt(7, item.qty());
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            conn.commit();
        } catch (SQLException e) {
            PostgresDatabase.rollbackQuietly(conn);
            if (PostgresDatabase.isUniqueViolation(e)) {
                String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
                throw new DuplicateRecordException(msg.contains("request_id") ? "request_id" : "id");
            }
            throw PostgresDatabase.sqlError("inserting order " + order.id(), e);
        } finally {
            PostgresDatabase.closeQuietly(conn);
        }
    }

    @Override
    public Optional<Order> findById(String id) {
        if (id == null) return Optional.empty();
        return findSingle(SELECT_BY_ID, id);
    }

    @Override
    public Optional<Order> findByRequestId(String requestId) {
        if (requestId == null) return Optional.empty();
        return findSingle(SELECT_BY_REQUEST_ID, requestId);
    }

    @Override
    public List<Order> findAll() {
        try (Connection conn = db.openConnection()) {
            Map<String, List<OrderItem>> itemsByOrder = loadItemsGrouped(conn, SELECT_ALL_ITEMS, null);
            List<Order> result = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(SELECT_ALL);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String orderId = rs.getString("id");
                    result.add(mapOrder(rs, itemsByOrder.getOrDefault(orderId, List.of())));
                }
            }
            return List.copyOf(result);
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("listing all orders", e);
        }
    }

    @Override
    public List<Order> findByCustomerEmail(String email) {
        if (email == null) return List.of();
        try (Connection conn = db.openConnection()) {
            Map<String, List<OrderItem>> itemsByOrder = loadItemsGrouped(conn, SELECT_ITEMS_BY_CUSTOMER, email);
            List<Order> result = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(SELECT_BY_CUSTOMER)) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String orderId = rs.getString("id");
                        result.add(mapOrder(rs, itemsByOrder.getOrDefault(orderId, List.of())));
                    }
                }
            }
            return List.copyOf(result);
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("listing customer orders", e);
        }
    }

    @Override
    public boolean updateStatus(String id, OrderStatus expectedFrom, OrderStatus to) {
        if (id == null || expectedFrom == null || to == null) return false;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {
            ps.setString(1, to.code());
            ps.setString(2, id);
            ps.setString(3, expectedFrom.code());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("updating status for order " + id, e);
        }
    }

    private Optional<Order> findSingle(String sql, String key) {
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                String orderId = rs.getString("id");
                List<OrderItem> items = loadItemsForOrder(conn, orderId);
                return Optional.of(mapOrder(rs, items));
            }
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("finding order", e);
        }
    }

    private static List<OrderItem> loadItemsForOrder(Connection conn, String orderId) throws SQLException {
        List<OrderItem> items = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT_ITEMS_BY_ORDER)) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapItem(rs));
                }
            }
        }
        return items;
    }

    private static Map<String, List<OrderItem>> loadItemsGrouped(
            Connection conn, String sql, String param) throws SQLException {
        Map<String, List<OrderItem>> grouped = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param != null) ps.setString(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String orderId = rs.getString("order_id");
                    grouped.computeIfAbsent(orderId, k -> new ArrayList<>()).add(mapItem(rs));
                }
            }
        }
        return grouped;
    }

    private static OrderItem mapItem(ResultSet rs) throws SQLException {
        return new OrderItem(
                rs.getInt("product_id"),
                rs.getString("product_name"),
                rs.getLong("unit_price"),
                rs.getString("size"),
                rs.getString("color"),
                rs.getInt("qty"));
    }

    private static Order mapOrder(ResultSet rs, List<OrderItem> items) throws SQLException {
        Shipping shipping = new Shipping(
                rs.getString("ship_name"),
                rs.getString("ship_phone"),
                rs.getString("ship_email"),
                rs.getString("ship_address"),
                rs.getString("ship_district"),
                rs.getString("ship_city"));
        return new Order(
                rs.getString("id"),
                rs.getTimestamp("created_at").toInstant(),
                List.copyOf(items),
                rs.getLong("total"),
                rs.getString("pay"),
                OrderStatus.fromCode(rs.getString("status")),
                rs.getString("customer_name"),
                rs.getString("customer_email"),
                shipping,
                rs.getString("request_id"));
    }
}
