package vn.noma.shop.http;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.noma.shop.controller.ProductController.ProductView;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.Color;
import vn.noma.shop.model.ImportRecord;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderItem;
import vn.noma.shop.model.Product;

/** Đổi đối tượng nghiệp vụ sang cấu trúc JSON đúng hình dạng mà GUI (types.ts / data.ts) đang dùng. */
final class ApiMapper {
    private static final DateTimeFormatter DMY =
            DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private ApiMapper() {}

    static String date(Instant t) {
        return DMY.format(t);
    }

    static Map<String, Object> user(Account a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", a.name());
        m.put("email", a.email());
        m.put("role", a.role().code());
        return m;
    }

    static Map<String, Object> product(Product p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("name", p.name());
        m.put("category", p.category());
        m.put("price", p.price());
        if (p.oldPrice() != null) m.put("oldPrice", p.oldPrice());
        m.put("color", p.color());
        m.put("colors", p.colors().stream().map(ApiMapper::color).toList());
        m.put("sizes", p.sizes());
        m.put("description", p.description());
        if (p.isNew()) m.put("isNew", true);
        return m;
    }

    private static Map<String, Object> color(Color c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", c.name());
        m.put("hex", c.hex());
        return m;
    }

    static Map<String, Object> productView(ProductView v) {
        Map<String, Object> m = product(v.product());
        m.put("stock", new LinkedHashMap<>(v.stock()));
        return m;
    }

    static Map<String, Object> order(Order o, Map<Integer, Product> catalog) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", o.id());
        m.put("date", date(o.createdAt()));
        m.put("items", o.items().stream().map(it -> item(it, catalog)).toList());
        m.put("total", o.total());
        m.put("pay", o.pay());
        m.put("status", o.status().code());
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", o.customerName());
        customer.put("email", o.customerEmail());
        m.put("customer", customer);
        Map<String, Object> ship = new LinkedHashMap<>();
        ship.put("name", o.shipping().name());
        ship.put("phone", o.shipping().phone());
        ship.put("email", o.shipping().email());
        ship.put("address", o.shipping().address());
        ship.put("district", o.shipping().district());
        ship.put("city", o.shipping().city());
        m.put("shipping", ship);
        if (o.requestId() != null) m.put("requestId", o.requestId());
        return m;
    }

    static List<Map<String, Object>> orders(List<Order> list, Map<Integer, Product> catalog) {
        return list.stream().map(o -> order(o, catalog)).toList();
    }

    /** Giống CartItem trong GUI: { product, size, color, qty } với tên/giá là giá tại thời điểm mua. */
    private static Map<String, Object> item(OrderItem it, Map<Integer, Product> catalog) {
        Product p = catalog.get(it.productId());
        Map<String, Object> pm = p != null ? product(p) : new LinkedHashMap<>();
        pm.put("id", it.productId());
        pm.put("name", it.productName());
        pm.put("price", it.unitPrice());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("product", pm);
        m.put("size", it.size());
        m.put("color", it.color());
        m.put("qty", it.qty());
        return m;
    }

    static Map<String, Object> importRecord(ImportRecord r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.id());
        m.put("date", date(r.createdAt()));
        m.put("productId", r.productId());
        m.put("qty", new LinkedHashMap<>(r.qty()));
        m.put("supplier", r.supplier());
        m.put("unitCost", r.unitCost());
        return m;
    }

    /** Stock của GUI: { "1": { "S": 24, ... }, ... } */
    static Map<String, Object> stock(Map<Integer, Map<String, Integer>> stock) {
        Map<String, Object> m = new LinkedHashMap<>();
        stock.forEach((pid, row) -> m.put(String.valueOf(pid), new LinkedHashMap<>(row)));
        return m;
    }
}
