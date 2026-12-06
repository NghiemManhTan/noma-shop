package vn.noma.shop.controller;

import static vn.noma.shop.controller.ControllerException.*;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.dao.OrderDAO;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.dao.StockDAO;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderItem;
import vn.noma.shop.model.OrderLine;
import vn.noma.shop.model.OrderStatus;
import vn.noma.shop.model.Product;
import vn.noma.shop.model.Shipping;
import vn.noma.shop.model.StockChange;

/**
 * Chức năng 3, 4, 6, 7, 8: giỏ hàng (báo giá), đặt hàng, xem đơn, hủy đơn, quản lý đơn của admin.
 *
 * Nguyên tắc: GUI chỉ gửi id + số lượng + form. Giá, phí ship, tổng tiền, thông tin khách đều do
 * Controller tự tính/tự lấy từ DB/phiên đăng nhập.
 */
public class OrderController {

    public static final long FREE_SHIP_FROM = 500_000;
    public static final long SHIP_FEE = 30_000;
    public static final int MAX_QTY_PER_LINE = 1000;
    public static final int MAX_LINES = 50;

    private static final Set<String> PAY_METHODS = Set.of("cod", "bank", "wallet");
    private static final Pattern PHONE = Pattern.compile("^(0|\\+84)\\d{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    public record Quote(long subtotal, long shipping, long total) {}

    public record PlaceOrderRequest(String requestId, List<OrderLine> lines, String pay, Shipping shipping) {}

    /** duplicate = true nghĩa là requestId này đã đặt rồi, trả lại đơn cũ (không tạo đơn mới, không trừ kho lần nữa). */
    public record PlaceResult(Order order, boolean duplicate) {}

    private final OrderDAO orderDAO;
    private final ProductDAO productDAO;
    private final StockDAO stockDAO;
    private final Clock clock;

    public OrderController(OrderDAO orderDAO, ProductDAO productDAO, StockDAO stockDAO) {
        this(orderDAO, productDAO, stockDAO, Clock.systemUTC());
    }

    public OrderController(OrderDAO orderDAO, ProductDAO productDAO, StockDAO stockDAO, Clock clock) {
        this.orderDAO = orderDAO;
        this.productDAO = productDAO;
        this.stockDAO = stockDAO;
        this.clock = clock;
    }

    /* ======================= Báo giá (giỏ hàng) ======================= */

    /** Tính tạm tính / phí ship / tổng cho một giỏ hàng. Miễn phí ship từ 500.000₫, ngược lại 30.000₫. */
    public Quote quote(List<OrderLine> lines) {
        if (lines == null) lines = List.of();
        if (lines.size() > MAX_LINES) throw badRequest("Too many items in one order.");
        long subtotal = 0;
        for (OrderLine l : lines) subtotal += validLineProduct(l).price() * l.qty();
        return priceOf(subtotal);
    }

    public static Quote priceOf(long subtotal) {
        long shipping = (subtotal == 0 || subtotal >= FREE_SHIP_FROM) ? 0 : SHIP_FEE;
        return new Quote(subtotal, shipping, subtotal + shipping);
    }

    /* ======================= Đặt hàng ======================= */

    public PlaceResult placeOrder(Account actor, PlaceOrderRequest req) {
        Access.requireLoggedIn(actor);

        String requestId = req.requestId() == null ? "" : req.requestId().trim();
        if (requestId.isEmpty() || requestId.length() > 100) throw badRequest("Missing or invalid request id.");

        // Chống đặt trùng: cùng requestId => trả lại đơn cũ.
        Optional<Order> dup = orderDAO.findByRequestId(requestId);
        if (dup.isPresent()) return replay(actor, dup.get());

        List<OrderLine> lines = req.lines() == null ? List.of() : req.lines();
        if (lines.isEmpty()) throw badRequest("Your cart is empty.");
        if (lines.size() > MAX_LINES) throw badRequest("Too many items in one order.");
        String pay = req.pay() == null ? "" : req.pay();
        if (!PAY_METHODS.contains(pay)) throw badRequest("Invalid payment method.");
        Shipping shipping = normalizeShipping(req.shipping());

        // Kiểm tra từng dòng + tồn kho. Các màu khác nhau của cùng (sản phẩm, size) dùng chung một kho.
        List<OrderItem> items = new ArrayList<>();
        Map<String, StockChange> demand = new LinkedHashMap<>();
        Map<Integer, Map<String, Integer>> stockCache = new HashMap<>();
        long subtotal = 0;
        for (OrderLine l : lines) {
            Product p = validLineProduct(l);
            Map<String, Integer> stock = stockCache.computeIfAbsent(p.id(), stockDAO::findByProduct);
            String key = p.id() + "|" + l.size();
            int used = demand.containsKey(key) ? demand.get(key).qty() : 0;
            int left = stock.getOrDefault(l.size(), 0) - used;
            if (l.qty() > left) {
                throw conflict("\"" + p.name() + "\" size " + l.size() + " only " + Math.max(left, 0) + " left in stock.");
            }
            demand.put(key, new StockChange(p.id(), l.size(), used + l.qty()));
            items.add(new OrderItem(p.id(), p.name(), p.price(), l.size(), l.color(), l.qty()));
            subtotal += p.price() * l.qty();
        }
        Quote quote = priceOf(subtotal); // tính lại ở server, không bao giờ lấy từ client

        // Trừ kho nguyên tử (chống 2 người mua món cuối cùng cùng lúc).
        List<StockChange> changes = List.copyOf(demand.values());
        if (!stockDAO.deductAll(changes)) {
            throw conflict("Stock has just changed. Please review your cart and try again.");
        }

        Order order = new Order(newOrderId(), clock.instant(), List.copyOf(items), quote.total(), pay,
                OrderStatus.PENDING, actor.name(), actor.email(), shipping, requestId);
        try {
            orderDAO.insert(order);
        } catch (DuplicateRecordException e) {
            stockDAO.addAll(changes); // hoàn kho vì đơn này không được lưu
            Optional<Order> existing = orderDAO.findByRequestId(requestId);
            if (existing.isPresent()) return replay(actor, existing.get());
            throw conflict("Could not save the order. Please try again.");
        } catch (RuntimeException e) {
            stockDAO.addAll(changes);
            throw e;
        }
        return new PlaceResult(order, false);
    }

    private PlaceResult replay(Account actor, Order existing) {
        // requestId của người khác thì không được trả đơn của họ.
        if (!existing.customerEmail().equals(actor.email())) throw badRequest("Invalid request id.");
        return new PlaceResult(existing, true);
    }

    /* ======================= Khách: xem / hủy đơn của mình ======================= */

    public List<Order> myOrders(Account actor) {
        Access.requireLoggedIn(actor);
        return orderDAO.findByCustomerEmail(actor.email());
    }

    /** Khách chỉ hủy được đơn của chính mình và chỉ khi còn pending. */
    public Order cancelMyOrder(Account actor, String orderId) {
        Access.requireLoggedIn(actor);
        Order o = orderDAO.findById(orderId == null ? "" : orderId)
                .filter(x -> x.customerEmail().equals(actor.email()))
                .orElseThrow(() -> notFound("Order not found.")); // không tiết lộ đơn của người khác có tồn tại hay không
        return changeStatus(o, OrderStatus.CANCELLED, false);
    }

    /* ======================= Admin ======================= */

    /** Tất cả đơn (mới nhất trước), có thể lọc theo trạng thái (null = tất cả). */
    public List<Order> listAll(Account actor, OrderStatus filter) {
        Access.requireAdmin(actor);
        return orderDAO.findAll().stream().filter(o -> filter == null || o.status() == filter).toList();
    }

    public Order getOrder(Account actor, String orderId) {
        Access.requireAdmin(actor);
        return orderDAO.findById(orderId == null ? "" : orderId).orElseThrow(() -> notFound("Order not found."));
    }

    /** Admin đổi trạng thái theo luồng pending -> confirmed -> shipping -> delivered (hoặc cancelled). */
    public Order updateStatus(Account actor, String orderId, OrderStatus to) {
        Access.requireAdmin(actor);
        if (to == null) throw badRequest("Invalid status.");
        Order o = orderDAO.findById(orderId == null ? "" : orderId).orElseThrow(() -> notFound("Order not found."));
        return changeStatus(o, to, true);
    }

    /* ======================= Nội bộ ======================= */

    private Order changeStatus(Order o, OrderStatus to, boolean admin) {
        if (!admin && o.status() != OrderStatus.PENDING) {
            throw conflict("You can only cancel an order while it is pending.");
        }
        if (!o.status().canGoTo(to)) {
            throw conflict("Cannot change status from \"" + o.status().label() + "\" to \"" + to.label() + "\".");
        }
        // Đổi trạng thái có điều kiện TRƯỚC, rồi mới hoàn kho => mỗi đơn chỉ được hoàn kho đúng 1 lần.
        if (!orderDAO.updateStatus(o.id(), o.status(), to)) {
            throw conflict("The order status has just changed. Please reload and try again.");
        }
        if (to == OrderStatus.CANCELLED) stockDAO.addAll(restoreChanges(o));
        return orderDAO.findById(o.id()).orElse(o.withStatus(to));
    }

    private static List<StockChange> restoreChanges(Order o) {
        Map<String, StockChange> sum = new LinkedHashMap<>();
        for (OrderItem it : o.items()) {
            sum.merge(it.productId() + "|" + it.size(), new StockChange(it.productId(), it.size(), it.qty()),
                    (a, b) -> new StockChange(a.productId(), a.size(), a.qty() + b.qty()));
        }
        return List.copyOf(sum.values());
    }

    private Product validLineProduct(OrderLine l) {
        if (l == null || l.qty() < 1 || l.qty() > MAX_QTY_PER_LINE) throw badRequest("Invalid order data.");
        Product p = productDAO.findById(l.productId()).orElseThrow(() -> badRequest("Invalid order data."));
        boolean colourOk = p.colors().stream().anyMatch(c -> c.name().equals(l.color()));
        if (!colourOk || !p.sizes().contains(l.size())) throw badRequest("Invalid order data.");
        return p;
    }

    private static Shipping normalizeShipping(Shipping s) {
        if (s == null) throw badRequest("Please enter the full shipping address.");
        String name = nz(s.name()).trim();
        String phone = nz(s.phone()).replaceAll("\\s", "");
        String email = nz(s.email()).trim();
        String address = nz(s.address()).trim();
        String district = nz(s.district()).trim();
        String city = nz(s.city()).trim();

        if (name.isEmpty()) throw badRequest("Please enter the recipient's full name.");
        if (!PHONE.matcher(phone).matches()) throw badRequest("Invalid phone number (e.g. 0901234567).");
        if (!email.isEmpty() && !EMAIL.matcher(email).matches()) throw badRequest("Invalid email address.");
        if (address.isEmpty() || district.isEmpty() || city.isEmpty()) throw badRequest("Please enter the full shipping address.");
        if (name.length() > 100 || email.length() > 254 || address.length() > 200 || district.length() > 100 || city.length() > 100) {
            throw badRequest("Some shipping fields are too long.");
        }
        return new Shipping(name, phone, email, address, district, city);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** Mã đơn dạng NM12345 (khớp GUI). Nếu trùng thì thử lại; DB vẫn có UNIQUE làm chốt cuối. */
    private String newOrderId() {
        for (int i = 0; i < 10; i++) {
            String id = "NM" + ThreadLocalRandom.current().nextInt(10_000, 100_000);
            if (orderDAO.findById(id).isEmpty()) return id;
        }
        return "NM" + ThreadLocalRandom.current().nextInt(1_000_000, 10_000_000);
    }
}
