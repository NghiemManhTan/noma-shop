package vn.noma.shop.dao.memory;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.noma.shop.model.Color;
import vn.noma.shop.model.ImportRecord;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderItem;
import vn.noma.shop.model.OrderStatus;
import vn.noma.shop.model.Product;
import vn.noma.shop.model.Shipping;

/** Dữ liệu mẫu sao chép từ data.ts và seed.ts của GUI. Chỉ dùng cho bản in-memory. */
final class SeedData {
    private SeedData() {}

    private static final List<String> SIZES = List.of("S", "M", "L", "XL");
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    static List<Product> products() {
        return List.of(
                p(1, "Basic Cotton T-Shirt", "T-Shirts", 249000, null, "#E8DFD0",
                        List.of(c("Cream", "#E8DFD0"), c("Black", "#222222"), c("Gray", "#A8A8A2")),
                        "Heavyweight 100% cotton, regular fit.", true),
                p(2, "Long-Sleeve Linen Shirt", "Shirts", 529000, null, "#CFC6B2",
                        List.of(c("Beige", "#CFC6B2"), c("White", "#F4F1EA")),
                        "Breathable linen with a softly structured fit. Works for the office and the weekend.", true),
                p(3, "Pleated Wide-Leg Trousers", "Pants", 459000, 590000L, "#6B6A5E",
                        List.of(c("Olive", "#6B6A5E"), c("Beige", "#CFC6B2"), c("Black", "#222222")),
                        "Pleated wide legs with a high waist. The fabric holds its shape and drapes naturally.", false),
                p(4, "Square-Neck Midi Dress", "Dresses", 649000, null, "#B5654A",
                        List.of(c("Brick", "#B5654A"), c("Black", "#222222")),
                        "A-line midi dress with a feminine square neckline and an adjustable drawstring waist.", true),
                p(5, "Lightweight Bomber Jacket", "Jackets", 799000, 990000L, "#3F4A3C",
                        List.of(c("Moss", "#3F4A3C"), c("Black", "#222222")),
                        "Lightweight nylon bomber with a mesh lining. Windproof and lightly water-resistant.", false),
                p(6, "Oversized Graphic T-Shirt", "T-Shirts", 289000, null, "#2A2825",
                        List.of(c("Black", "#222222"), c("White", "#F4F1EA")),
                        "Oversized fit with dropped shoulders and a small chest print. Soft compact cotton.", false),
                p(7, "Straight-Leg Jeans", "Pants", 559000, null, "#4B5D78",
                        List.of(c("Dark blue", "#4B5D78"), c("Light blue", "#8FA3BD")),
                        "Straight-leg jeans in slightly stretchy denim with a natural wash.", false),
                p(8, "Striped Oxford Shirt", "Shirts", 479000, null, "#9DB2C9",
                        List.of(c("Blue stripe", "#9DB2C9")),
                        "Fine-stripe oxford cotton with a classic button-down collar.", false));
    }

    static Map<Integer, Map<String, Integer>> stock() {
        Map<Integer, Map<String, Integer>> s = new LinkedHashMap<>();
        s.put(1, sz(24, 31, 18, 9));
        s.put(2, sz(6, 12, 4, 0));
        s.put(3, sz(10, 14, 3, 8));
        s.put(4, sz(7, 9, 5, 2));
        s.put(5, sz(4, 8, 8, 1));
        s.put(6, sz(15, 20, 20, 12));
        s.put(7, sz(0, 11, 13, 6));
        s.put(8, sz(9, 10, 7, 5));
        return s;
    }

    /** Mới nhất trước. */
    static List<ImportRecord> imports() {
        return List.of(
                new ImportRecord("IM003", day("28/05/2025"), 6, sz(10, 15, 15, 10), "Hoa Phat Garment Factory", 95000),
                new ImportRecord("IM002", day("20/05/2025"), 2, sz(10, 10, 10, 5), "Viet Linen Fabrics Co.", 210000),
                new ImportRecord("IM001", day("12/05/2025"), 1, sz(20, 30, 20, 10), "Hoa Phat Garment Factory", 85000));
    }

    /** Mới nhất trước. */
    static List<Order> orders() {
        List<Product> cat = products();
        List<Order> list = new ArrayList<>();
        list.add(order("NM48213", "01/06/2025", "cod", OrderStatus.PENDING, "Nguyễn Minh Anh", "minhanh@gmail.com",
                new Shipping("Nguyễn Minh Anh", "0901234567", "minhanh@gmail.com", "12 Nguyễn Huệ", "District 1", "Ho Chi Minh City"),
                249000L * 2 + 559000, item(cat, 1, "M", 2), item(cat, 7, "L", 1)));
        list.add(order("NM48190", "31/05/2025", "bank", OrderStatus.CONFIRMED, "Trần Quốc Bảo", "bao.tran@gmail.com",
                new Shipping("Trần Quốc Bảo", "0912345678", "bao.tran@gmail.com", "45 Lê Lợi", "Hai Chau District", "Da Nang"),
                799000, item(cat, 5, "L", 1)));
        list.add(order("NM48156", "30/05/2025", "wallet", OrderStatus.SHIPPING, "Lê Thu Hà", "thuha@gmail.com",
                new Shipping("Lê Thu Hà", "0987654321", "thuha@gmail.com", "8 Hue Street", "Hai Ba Trung District", "Hanoi"),
                649000L + 529000, item(cat, 4, "S", 1), item(cat, 2, "M", 1)));
        list.add(order("NM48101", "28/05/2025", "cod", OrderStatus.DELIVERED, "Phạm Gia Huy", "huy.pham@gmail.com",
                new Shipping("Phạm Gia Huy", "0933221100", "huy.pham@gmail.com", "99 Trần Phú", "Nha Trang", "Khanh Hoa"),
                289000L * 3, item(cat, 6, "XL", 3)));
        list.add(order("NM48077", "27/05/2025", "cod", OrderStatus.CANCELLED, "Võ Ngọc Lan", "lan.vo@gmail.com",
                new Shipping("Võ Ngọc Lan", "0977112233", "lan.vo@gmail.com", "5 Võ Văn Tần", "District 3", "Ho Chi Minh City"),
                459000L + 30000, item(cat, 3, "M", 1)));
        return list;
    }

    /* ---------- helpers ---------- */

    private static Product p(int id, String name, String category, long price, Long oldPrice, String color,
                             List<Color> colors, String description, boolean isNew) {
        return new Product(id, name, category, price, oldPrice, color, colors, SIZES, description, isNew);
    }

    private static Color c(String name, String hex) {
        return new Color(name, hex);
    }

    private static Map<String, Integer> sz(int s, int m, int l, int xl) {
        Map<String, Integer> row = new LinkedHashMap<>();
        row.put("S", s);
        row.put("M", m);
        row.put("L", l);
        row.put("XL", xl);
        return row;
    }

    private static java.time.Instant day(String dmy) {
        return LocalDate.parse(dmy, DMY).atStartOfDay(VN).toInstant();
    }

    private static OrderItem item(List<Product> catalog, int productId, String size, int qty) {
        Product p = catalog.stream().filter(x -> x.id() == productId).findFirst().orElseThrow();
        return new OrderItem(p.id(), p.name(), p.price(), size, p.colors().get(0).name(), qty);
    }

    private static Order order(String id, String date, String pay, OrderStatus status, String name, String email,
                               Shipping shipping, long total, OrderItem... items) {
        return new Order(id, day(date), List.of(items), total, pay, status, name, email, shipping, null);
    }
}
