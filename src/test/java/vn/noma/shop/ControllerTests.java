package vn.noma.shop;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import vn.noma.shop.controller.AccountController;
import vn.noma.shop.controller.ControllerException;
import vn.noma.shop.controller.ControllerException.Kind;
import vn.noma.shop.controller.OrderController;
import vn.noma.shop.controller.OrderController.PlaceOrderRequest;
import vn.noma.shop.controller.OrderController.PlaceResult;
import vn.noma.shop.controller.PasswordHasher;
import vn.noma.shop.controller.ProductController;
import vn.noma.shop.controller.StockController;
import vn.noma.shop.controller.StockController.ImportRequest;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.dao.OrderDAO;
import vn.noma.shop.dao.StockDAO;
import vn.noma.shop.dao.memory.InMemoryDatabase;
import vn.noma.shop.http.ApiServer;
import vn.noma.shop.http.Json;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.ImportRecord;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderLine;
import vn.noma.shop.model.StockChange;
import vn.noma.shop.model.OrderStatus;
import vn.noma.shop.model.Role;
import vn.noma.shop.model.Shipping;

/**
 * Bộ test tự chạy (không cần JUnit hay thư viện ngoài): java -cp out vn.noma.shop.ControllerTests
 * Kết thúc bằng exit code 0 nếu tất cả đạt, 1 nếu có test hỏng.
 * Muốn chuyển sang JUnit 5: mỗi lệnh test("tên", () -> {...}) tương ứng một method @Test.
 */
public final class ControllerTests {

    /* =============================== mini framework =============================== */

    private static int passed = 0;
    private static final List<String> failures = new ArrayList<>();

    private interface Check {
        void run() throws Exception;
    }

    private static void test(String name, Check check) {
        try {
            check.run();
            passed++;
            System.out.println("  ok    " + name);
        } catch (Throwable t) {
            failures.add(name + " -> " + t);
            System.out.println("  FAIL  " + name + "\n          " + t);
            if (!(t instanceof AssertionError)) t.printStackTrace(System.out);
        }
    }

    private static void isTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void eq(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + " (expected <" + expected + "> but was <" + actual + ">)");
        }
    }

    /** Mong đợi ControllerException đúng loại; nếu có contains thì thông báo phải chứa chuỗi đó. */
    private static void fails(Kind kind, String contains, Check check) throws Exception {
        try {
            check.run();
        } catch (ControllerException e) {
            eq(kind, e.kind(), "exception kind (message: " + e.getMessage() + ")");
            if (contains != null) isTrue(e.getMessage().contains(contains), "message <" + e.getMessage() + "> should contain <" + contains + ">");
            return;
        }
        throw new AssertionError("Expected ControllerException " + kind + " but nothing was thrown");
    }

    /* =============================== fixtures =============================== */

    private static final class MutableClock extends Clock {
        private volatile Instant now = Instant.parse("2026-12-05T03:00:00Z");

        void advance(Duration d) { now = now.plus(d); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static final class Env {
        final InMemoryDatabase db = InMemoryDatabase.seeded();
        final MutableClock clock = new MutableClock();
        final AccountController accounts = new AccountController(db.accounts, clock);
        final ProductController products = new ProductController(db.products, db.stock);
        final OrderController orders = new OrderController(db.orders, db.products, db.stock, clock);
        final StockController stock = new StockController(db.stock, db.products, db.imports, clock);
        private Account admin;

        Account admin() {
            if (admin == null) {
                accounts.ensureAdmin("Admin", "admin@noma.vn", "admin123");
                admin = db.accounts.findByEmail("admin@noma.vn").orElseThrow();
            }
            return admin;
        }

        Account customer(String email) {
            return accounts.register("Customer " + email, email, "secret123").account();
        }

        int stockOf(int productId, String size) {
            return db.stock.findByProduct(productId).getOrDefault(size, 0);
        }

        PlaceResult place(Account who, String requestId, OrderLine... lines) {
            return orders.placeOrder(who, new PlaceOrderRequest(requestId, List.of(lines), "cod", ship()));
        }
    }

    private static Shipping ship() {
        return new Shipping("An Nguyen", "0901 234 567", "an@example.com", "12 Le Loi", "District 1", "Ho Chi Minh City");
    }

    private static OrderLine line(int productId, String size, String color, int qty) {
        return new OrderLine(productId, size, color, qty);
    }

    /* =============================== main =============================== */

    public static void main(String[] args) throws Exception {
        System.out.println("== PasswordHasher ==");
        passwordTests();
        System.out.println("== Accounts ==");
        accountTests();
        System.out.println("== Products ==");
        productTests();
        System.out.println("== Orders ==");
        orderTests();
        System.out.println("== Order failure paths (compensation) ==");
        compensationTests();
        System.out.println("== Order status / cancel ==");
        statusTests();
        System.out.println("== Stock & imports ==");
        stockTests();
        System.out.println("== DAO contract (reusable for the JDBC implementation) ==");
        daoContractTests();
        System.out.println("== JSON ==");
        jsonTests();
        System.out.println("== HTTP API ==");
        httpTests();

        System.out.println();
        System.out.println(passed + " passed, " + failures.size() + " failed");
        if (!failures.isEmpty()) {
            failures.forEach(f -> System.out.println("  - " + f));
            System.exit(1);
        }
    }

    /* =============================== tests =============================== */

    private static void passwordTests() {
        test("hash is salted, not the plain password, and verifies", () -> {
            String h1 = PasswordHasher.hash("secret123");
            String h2 = PasswordHasher.hash("secret123");
            isTrue(!h1.contains("secret123"), "hash must not contain the password");
            isTrue(!h1.equals(h2), "two hashes of the same password must differ (random salt)");
            isTrue(PasswordHasher.verify("secret123", h1), "correct password verifies");
            isTrue(!PasswordHasher.verify("secret124", h1), "wrong password fails");
            isTrue(!PasswordHasher.verify("secret123", "garbage"), "malformed stored hash fails safely");
        });
    }

    private static void accountTests() {
        test("register: ok, email lower-cased, role customer, password hashed", () -> {
            Env e = new Env();
            var r = e.accounts.register("  An Nguyen ", " AN@Example.COM ", "secret123");
            eq("An Nguyen", r.account().name(), "name trimmed");
            eq("an@example.com", r.account().email(), "email normalised");
            eq(Role.CUSTOMER, r.account().role(), "role");
            isTrue(r.token().length() >= 40, "token should be long and random");
            isTrue(r.account().passwordHash().startsWith("pbkdf2_sha256$"), "password must be stored hashed");
        });

        test("register: duplicate email (any letter case) -> 409", () -> {
            Env e = new Env();
            e.customer("dup@example.com");
            fails(Kind.CONFLICT, "already registered", () -> e.accounts.register("X", "DUP@example.com", "secret123"));
        });

        test("register: validation messages", () -> {
            Env e = new Env();
            fails(Kind.BAD_REQUEST, "full name", () -> e.accounts.register(" ", "a@b.co", "secret123"));
            fails(Kind.BAD_REQUEST, "Invalid email", () -> e.accounts.register("A", "not-an-email", "secret123"));
            fails(Kind.BAD_REQUEST, "at least 6", () -> e.accounts.register("A", "a@b.co", "12345"));
            fails(Kind.BAD_REQUEST, "too long", () -> e.accounts.register("A", "a@b.co", "x".repeat(129)));
        });

        test("login: success; wrong password and unknown email give the SAME message", () -> {
            Env e = new Env();
            e.customer("u@example.com");
            eq("u@example.com", e.accounts.login("U@EXAMPLE.com", "secret123").account().email(), "login ok");
            ControllerException wrong = null, unknown = null;
            try { e.accounts.login("u@example.com", "nope-nope"); } catch (ControllerException x) { wrong = x; }
            try { e.accounts.login("nobody@example.com", "secret123"); } catch (ControllerException x) { unknown = x; }
            isTrue(wrong != null && unknown != null, "both must fail");
            eq(Kind.UNAUTHORIZED, wrong.kind(), "kind");
            eq(wrong.getMessage(), unknown.getMessage(), "no account enumeration");
        });

        test("login: 5 failures lock the email for 5 minutes, then it works again", () -> {
            Env e = new Env();
            e.customer("lock@example.com");
            for (int i = 0; i < 5; i++) {
                fails(Kind.UNAUTHORIZED, null, () -> e.accounts.login("lock@example.com", "wrong-pass"));
            }
            fails(Kind.TOO_MANY_REQUESTS, "Too many", () -> e.accounts.login("lock@example.com", "secret123"));
            e.clock.advance(Duration.ofMinutes(6));
            eq("lock@example.com", e.accounts.login("lock@example.com", "secret123").account().email(), "unlocked");
        });

        test("authenticate: valid, unknown, expired (8h) and logged-out tokens", () -> {
            Env e = new Env();
            String token = e.accounts.register("T", "t@example.com", "secret123").token();
            eq("t@example.com", e.accounts.authenticate(token).email(), "valid token");
            fails(Kind.UNAUTHORIZED, null, () -> e.accounts.authenticate(null));
            fails(Kind.UNAUTHORIZED, null, () -> e.accounts.authenticate("made-up-token"));

            String t2 = e.accounts.login("t@example.com", "secret123").token();
            e.accounts.logout(t2);
            fails(Kind.UNAUTHORIZED, null, () -> e.accounts.authenticate(t2));

            e.clock.advance(Duration.ofHours(9));
            fails(Kind.UNAUTHORIZED, "expired", () -> e.accounts.authenticate(token));
        });

        test("admin-only operations reject customers (403) and anonymous (401)", () -> {
            Env e = new Env();
            Account c = e.customer("c@example.com");
            fails(Kind.FORBIDDEN, null, () -> e.orders.listAll(c, null));
            fails(Kind.FORBIDDEN, null, () -> e.stock.overview(c));
            fails(Kind.FORBIDDEN, null, () -> e.stock.history(c));
            fails(Kind.FORBIDDEN, null, () -> e.orders.updateStatus(c, "NM48213", OrderStatus.CONFIRMED));
            fails(Kind.UNAUTHORIZED, null, () -> e.orders.listAll(null, null));
        });

        test("ensureAdmin creates an admin once and does not overwrite it", () -> {
            Env e = new Env();
            e.accounts.ensureAdmin("Admin", "boss@noma.vn", "first-pass");
            e.accounts.ensureAdmin("Other", "boss@noma.vn", "second-pass");
            eq(Role.ADMIN, e.db.accounts.findByEmail("boss@noma.vn").orElseThrow().role(), "role");
            eq("Admin", e.db.accounts.findByEmail("boss@noma.vn").orElseThrow().name(), "unchanged");
            e.accounts.login("boss@noma.vn", "first-pass");
        });
    }

    private static void productTests() {
        test("search: all, category, text, price range and sorting follow the GUI rules", () -> {
            Env e = new Env();
            eq(8, e.products.search(null).size(), "all products");
            eq(2, e.products.search(new ProductController.Query("Pants", null, null, null, null)).size(), "category Pants");
            eq(8, e.products.search(new ProductController.Query("All", null, null, null, null)).size(), "category All");
            // "shirt" matches name OR category: both T-Shirts (1,6) and Shirts (2,8)
            eq(4, e.products.search(new ProductController.Query(null, "shirt", null, null, null)).size(), "text shirt");
            eq(2, e.products.search(new ProductController.Query(null, null, null, 300000L, null)).size(), "max price 300k");
            var asc = e.products.search(new ProductController.Query(null, null, null, null, "asc"));
            var desc = e.products.search(new ProductController.Query(null, null, null, null, "desc"));
            eq(249000L, asc.get(0).product().price(), "cheapest first");
            eq(799000L, desc.get(0).product().price(), "most expensive first");
        });

        test("get: includes per-size stock; unknown id -> 404", () -> {
            Env e = new Env();
            var v = e.products.get(5);
            eq(1, v.stock().get("XL"), "bomber XL stock");
            eq(List.of("S", "M", "L", "XL"), List.copyOf(v.stock().keySet()), "size order");
            fails(Kind.NOT_FOUND, null, () -> e.products.get(999));
        });
    }

    private static void orderTests() {
        test("quote: shipping fee below 500,000, free from 500,000, zero for empty cart", () -> {
            Env e = new Env();
            var small = e.orders.quote(List.of(line(1, "M", "Cream", 2))); // 498,000
            eq(498000L, small.subtotal(), "subtotal");
            eq(30000L, small.shipping(), "shipping fee");
            eq(528000L, small.total(), "total");
            var big = e.orders.quote(List.of(line(1, "M", "Cream", 3))); // 747,000
            eq(0L, big.shipping(), "free shipping");
            var empty = e.orders.quote(List.of());
            eq(0L, empty.total(), "empty cart");
            fails(Kind.BAD_REQUEST, "Invalid order data", () -> e.orders.quote(List.of(line(1, "M", "Pink", 1))));
        });

        test("shipping fee boundary: 499,999 pays, 500,000 is free", () -> {
            eq(30000L, OrderController.priceOf(499_999).shipping(), "just below the threshold");
            eq(0L, OrderController.priceOf(500_000).shipping(), "exactly at the threshold");
            Env e = new Env();
            eq(0L, e.orders.quote(List.of(line(2, "M", "Beige", 1))).shipping(), "529,000 cart is free");
        });

        test("place order: price computed by server, stock deducted, customer taken from account", () -> {
            Env e = new Env();
            Account c = e.customer("buyer@example.com");
            int before = e.stockOf(1, "M");
            PlaceResult r = e.place(c, "req-1", line(1, "M", "Cream", 2));
            Order o = r.order();
            isTrue(!r.duplicate(), "new order");
            eq(OrderStatus.PENDING, o.status(), "status");
            eq(528000L, o.total(), "498,000 + 30,000 shipping");
            eq("buyer@example.com", o.customerEmail(), "customer from account");
            eq("0901234567", o.shipping().phone(), "phone spaces removed");
            eq(249000L, o.items().get(0).unitPrice(), "price snapshot from catalog");
            isTrue(o.id().matches("NM\\d{5,7}"), "order id format: " + o.id());
            eq(before - 2, e.stockOf(1, "M"), "stock deducted");
            eq(1, e.orders.myOrders(c).size(), "appears in my orders");
        });

        test("place order: free shipping above 500,000", () -> {
            Env e = new Env();
            PlaceResult r = e.place(e.customer("f@example.com"), "req-f", line(5, "L", "Moss", 1));
            eq(799000L, r.order().total(), "no shipping fee");
        });

        test("place order: same requestId twice -> same order, stock deducted once", () -> {
            Env e = new Env();
            Account c = e.customer("idem@example.com");
            int before = e.stockOf(6, "L");
            PlaceResult a = e.place(c, "req-same", line(6, "L", "Black", 1));
            PlaceResult b = e.place(c, "req-same", line(6, "L", "Black", 1));
            isTrue(!a.duplicate() && b.duplicate(), "second call is a replay");
            eq(a.order().id(), b.order().id(), "same order");
            eq(before - 1, e.stockOf(6, "L"), "deducted exactly once");
            eq(1, e.orders.myOrders(c).size(), "only one order");
        });

        test("place order: another customer's requestId is rejected (no data leak)", () -> {
            Env e = new Env();
            Account a = e.customer("a@example.com");
            Account b = e.customer("b@example.com");
            e.place(a, "shared-key", line(6, "L", "Black", 1));
            fails(Kind.BAD_REQUEST, "Invalid request id", () -> e.place(b, "shared-key", line(6, "L", "Black", 1)));
        });

        test("place order: not enough stock -> 409 with the GUI message, nothing deducted", () -> {
            Env e = new Env();
            Account c = e.customer("s@example.com");
            fails(Kind.CONFLICT, "\"Long-Sleeve Linen Shirt\" size XL only 0 left in stock.",
                    () -> e.place(c, "r1", line(2, "XL", "Beige", 1)));
            fails(Kind.CONFLICT, "only 4 left", () -> e.place(c, "r2", line(2, "L", "Beige", 5)));
            eq(4, e.stockOf(2, "L"), "stock untouched");
            eq(0, e.orders.myOrders(c).size(), "no order created");
        });

        test("place order: two colours of the same size share one stock; no partial deduction", () -> {
            Env e = new Env();
            Account c = e.customer("shared@example.com");
            // Bomber XL has exactly 1 unit; Moss x1 + Black x1 needs 2
            fails(Kind.CONFLICT, "only 0 left", () -> e.place(c, "r1",
                    line(5, "XL", "Moss", 1), line(5, "XL", "Black", 1)));
            eq(1, e.stockOf(5, "XL"), "nothing was deducted");
            PlaceResult ok = e.place(c, "r2", line(5, "XL", "Black", 1));
            eq(0, e.stockOf(5, "XL"), "last unit sold");
            eq(1, ok.order().items().size(), "one line");
        });

        test("place order: input validation", () -> {
            Env e = new Env();
            Account c = e.customer("v@example.com");
            OrderLine ok = line(1, "M", "Cream", 1);
            fails(Kind.BAD_REQUEST, "cart is empty", () -> e.place(c, "r1"));
            fails(Kind.BAD_REQUEST, "request id", () -> e.place(c, " ", ok));
            fails(Kind.BAD_REQUEST, "Invalid order data", () -> e.place(c, "r2", line(1, "M", "Cream", 0)));
            fails(Kind.BAD_REQUEST, "Invalid order data", () -> e.place(c, "r3", line(1, "XXL", "Cream", 1)));
            fails(Kind.BAD_REQUEST, "Invalid order data", () -> e.place(c, "r4", line(1, "M", "Pink", 1)));
            fails(Kind.BAD_REQUEST, "Invalid order data", () -> e.place(c, "r5", line(999, "M", "Cream", 1)));
            fails(Kind.BAD_REQUEST, "payment", () -> e.orders.placeOrder(c,
                    new PlaceOrderRequest("r6", List.of(ok), "bitcoin", ship())));
            fails(Kind.BAD_REQUEST, "phone", () -> e.orders.placeOrder(c, new PlaceOrderRequest("r7", List.of(ok), "cod",
                    new Shipping("A", "12345", "", "x", "y", "z"))));
            fails(Kind.BAD_REQUEST, "recipient", () -> e.orders.placeOrder(c, new PlaceOrderRequest("r8", List.of(ok), "cod",
                    new Shipping(" ", "0901234567", "", "x", "y", "z"))));
            fails(Kind.BAD_REQUEST, "email", () -> e.orders.placeOrder(c, new PlaceOrderRequest("r9", List.of(ok), "cod",
                    new Shipping("A", "0901234567", "bad-email", "x", "y", "z"))));
            fails(Kind.BAD_REQUEST, "shipping address", () -> e.orders.placeOrder(c, new PlaceOrderRequest("r10", List.of(ok), "cod",
                    new Shipping("A", "+84901234567", "", "", "y", "z"))));
            eq(0, e.orders.myOrders(c).size(), "no order created by any invalid request");
            eq(31, e.stockOf(1, "M"), "stock untouched");
        });

        test("concurrency: 12 buyers race for the last unit -> exactly one wins", () -> {
            Env e = new Env();
            List<Account> buyers = new ArrayList<>();
            for (int i = 0; i < 12; i++) buyers.add(e.customer("race" + i + "@example.com"));
            AtomicInteger wins = new AtomicInteger();
            AtomicInteger conflicts = new AtomicInteger();
            runParallel(12, i -> {
                try {
                    e.place(buyers.get(i), "race-" + i, line(5, "XL", "Moss", 1));
                    wins.incrementAndGet();
                } catch (ControllerException ex) {
                    if (ex.kind() == Kind.CONFLICT) conflicts.incrementAndGet();
                }
                return null;
            });
            eq(1, wins.get(), "exactly one order succeeds");
            eq(11, conflicts.get(), "everyone else gets a stock conflict");
            eq(0, e.stockOf(5, "XL"), "stock never goes negative");
        });

        test("concurrency: 8 identical retries (same requestId) create ONE order and deduct once", () -> {
            Env e = new Env();
            Account c = e.customer("retry@example.com");
            int before = e.stockOf(6, "L");
            List<String> ids = java.util.Collections.synchronizedList(new ArrayList<>());
            runParallel(8, i -> {
                ids.add(e.place(c, "same-key", line(6, "L", "Black", 1)).order().id());
                return null;
            });
            eq(1, Set.copyOf(ids).size(), "all retries return the same order");
            eq(before - 1, e.stockOf(6, "L"), "stock deducted exactly once");
            eq(1, e.orders.myOrders(c).size(), "one order stored");
        });
    }

    /* ---- DAO giả lập lỗi, để kiểm tra các nhánh hoàn tác một cách xác định ---- */

    private static class StockDelegate implements StockDAO {
        final StockDAO d;
        StockDelegate(StockDAO d) { this.d = d; }
        @Override public Map<Integer, Map<String, Integer>> findAll() { return d.findAll(); }
        @Override public Map<String, Integer> findByProduct(int id) { return d.findByProduct(id); }
        @Override public boolean deductAll(List<StockChange> c) { return d.deductAll(c); }
        @Override public void addAll(List<StockChange> c) { d.addAll(c); }
    }

    private static class OrderDelegate implements OrderDAO {
        final OrderDAO d;
        OrderDelegate(OrderDAO d) { this.d = d; }
        @Override public void insert(Order o) { d.insert(o); }
        @Override public java.util.Optional<Order> findById(String id) { return d.findById(id); }
        @Override public java.util.Optional<Order> findByRequestId(String r) { return d.findByRequestId(r); }
        @Override public List<Order> findAll() { return d.findAll(); }
        @Override public List<Order> findByCustomerEmail(String e) { return d.findByCustomerEmail(e); }
        @Override public boolean updateStatus(String id, OrderStatus from, OrderStatus to) { return d.updateStatus(id, from, to); }
    }

    private static void compensationTests() {
        test("stock taken by someone else between the check and the deduct -> 409, no order saved", () -> {
            Env e = new Env();
            StockDAO racy = new StockDelegate(e.db.stock) {
                @Override public boolean deductAll(List<StockChange> c) { return false; }
            };
            OrderController oc = new OrderController(e.db.orders, e.db.products, racy, e.clock);
            Account c = e.customer("racy@example.com");
            fails(Kind.CONFLICT, "just changed", () -> oc.placeOrder(c,
                    new PlaceOrderRequest("r1", List.of(line(6, "L", "Black", 1)), "cod", ship())));
            eq(0, e.orders.myOrders(c).size(), "no order");
        });

        test("order cannot be saved (DB error) -> stock is given back and the error is not swallowed", () -> {
            Env e = new Env();
            OrderDAO broken = new OrderDelegate(e.db.orders) {
                @Override public void insert(Order o) { throw new IllegalStateException("db down"); }
            };
            OrderController oc = new OrderController(broken, e.db.products, e.db.stock, e.clock);
            Account c = e.customer("broken@example.com");
            int before = e.stockOf(6, "L");
            try {
                oc.placeOrder(c, new PlaceOrderRequest("r1", List.of(line(6, "L", "Black", 2)), "cod", ship()));
                throw new AssertionError("should have failed");
            } catch (IllegalStateException expected) {
                eq("db down", expected.getMessage(), "original error propagates");
            }
            eq(before, e.stockOf(6, "L"), "stock restored");
        });

        test("lost idempotency race (UNIQUE violation on insert): stock restored, winner's order returned", () -> {
            Env e = new Env();
            Account c = e.customer("lost@example.com");
            int before = e.stockOf(6, "L");
            Order winner = new Order("NM99999", e.clock.instant(),
                    List.of(new vn.noma.shop.model.OrderItem(6, "Oversized Graphic T-Shirt", 289000, "L", "Black", 1)),
                    319000, "cod", OrderStatus.PENDING, c.name(), c.email(), ship(), "key-1");
            OrderDAO racing = new OrderDelegate(e.db.orders) {
                @Override public void insert(Order o) {
                    d.insert(winner);                       // "request khác" ghi vào trước
                    throw new DuplicateRecordException("request_id"); // rồi INSERT của mình bị UNIQUE từ chối
                }
            };
            OrderController oc = new OrderController(racing, e.db.products, e.db.stock, e.clock);
            PlaceResult r = oc.placeOrder(c, new PlaceOrderRequest("key-1", List.of(line(6, "L", "Black", 1)), "cod", ship()));
            isTrue(r.duplicate(), "treated as replay");
            eq("NM99999", r.order().id(), "winner's order");
            eq(before, e.stockOf(6, "L"), "our own deduction was given back");
        });

        test("import: if the receipt cannot be saved the stock increase is rolled back", () -> {
            Env e = new Env();
            vn.noma.shop.dao.ImportDAO broken = new vn.noma.shop.dao.ImportDAO() {
                @Override public void insert(ImportRecord r) { throw new IllegalStateException("db down"); }
                @Override public List<ImportRecord> findAll() { return e.db.imports.findAll(); }
                @Override public int nextNumber() { return e.db.imports.nextNumber(); }
            };
            StockController sc = new StockController(e.db.stock, e.db.products, broken, e.clock);
            int before = e.stockOf(1, "M");
            try {
                sc.importStock(e.admin(), new ImportRequest(1, Map.of("M", 7), "Acme", 1000));
                throw new AssertionError("should have failed");
            } catch (IllegalStateException expected) {
                // ok
            }
            eq(before, e.stockOf(1, "M"), "stock rolled back");
        });
    }

    /**
     * Hợp đồng mà MỌI bản cài đặt DAO phải thoả. Bạn Database có thể chạy lại đúng các kiểm tra này
     * với bản JDBC (thay InMemoryDatabase.seeded() bằng DAO của bạn ấy, dữ liệu mẫu giống seed).
     */
    private static void daoContractTests() {
        test("StockDAO.deductAll is all-or-nothing", () -> {
            Env e = new Env();
            // Bomber (5): S=4, XL=1
            isTrue(!e.db.stock.deductAll(List.of(new StockChange(5, "S", 2), new StockChange(5, "XL", 2))), "XL is short -> false");
            eq(4, e.stockOf(5, "S"), "S untouched when another line fails");
            eq(1, e.stockOf(5, "XL"), "XL untouched");
            isTrue(!e.db.stock.deductAll(List.of(new StockChange(5, "S", 1), new StockChange(404, "M", 1))), "unknown product -> false");
            eq(4, e.stockOf(5, "S"), "still untouched");
            isTrue(e.db.stock.deductAll(List.of(new StockChange(5, "S", 2), new StockChange(5, "XL", 1))), "enough -> true");
            eq(2, e.stockOf(5, "S"), "S deducted");
            eq(0, e.stockOf(5, "XL"), "XL deducted");
            isTrue(!e.db.stock.deductAll(List.of(new StockChange(5, "XL", 1))), "empty now -> false");
            // cùng (product,size) xuất hiện 2 lần trong một lệnh phải được cộng dồn khi kiểm tra
            isTrue(!e.db.stock.deductAll(List.of(new StockChange(5, "S", 2), new StockChange(5, "S", 1))), "2+1 > 2 -> false");
            eq(2, e.stockOf(5, "S"), "untouched");
        });

        test("StockDAO.addAll creates missing rows and adds to existing ones", () -> {
            Env e = new Env();
            e.db.stock.addAll(List.of(new StockChange(2, "XL", 3), new StockChange(2, "S", 1)));
            eq(3, e.stockOf(2, "XL"), "row 0 -> 3");
            eq(7, e.stockOf(2, "S"), "6 + 1");
            e.db.stock.addAll(List.of(new StockChange(2, "XXL", 5)));
            eq(5, e.stockOf(2, "XXL"), "new size row created");
        });

        test("OrderDAO.updateStatus is compare-and-set", () -> {
            Env e = new Env();
            isTrue(!e.db.orders.updateStatus("NM48213", OrderStatus.CONFIRMED, OrderStatus.SHIPPING), "wrong expected status -> false");
            eq(OrderStatus.PENDING, e.db.orders.findById("NM48213").orElseThrow().status(), "unchanged");
            isTrue(e.db.orders.updateStatus("NM48213", OrderStatus.PENDING, OrderStatus.CONFIRMED), "right expected status -> true");
            isTrue(!e.db.orders.updateStatus("NM48213", OrderStatus.PENDING, OrderStatus.CANCELLED), "second attempt loses");
            isTrue(!e.db.orders.updateStatus("NOPE", OrderStatus.PENDING, OrderStatus.CONFIRMED), "unknown id -> false");
        });

        test("OrderDAO.insert rejects duplicate id and duplicate requestId; lookups work", () -> {
            Env e = new Env();
            Account c = e.customer("dao@example.com");
            Order o = e.place(c, "dao-key", line(6, "L", "Black", 1)).order();
            try {
                e.db.orders.insert(o);
                throw new AssertionError("duplicate id must be rejected");
            } catch (DuplicateRecordException ex) {
                // ok
            }
            Order sameKey = new Order("NM11111", o.createdAt(), o.items(), o.total(), o.pay(), o.status(),
                    o.customerName(), o.customerEmail(), o.shipping(), "dao-key");
            try {
                e.db.orders.insert(sameKey);
                throw new AssertionError("duplicate requestId must be rejected");
            } catch (DuplicateRecordException ex) {
                eq("request_id", ex.field(), "field name");
            }
            eq(o.id(), e.db.orders.findByRequestId("dao-key").orElseThrow().id(), "findByRequestId");
            eq(o.id(), e.db.orders.findByCustomerEmail("dao@example.com").get(0).id(), "findByCustomerEmail");
            eq(o.id(), e.db.orders.findAll().get(0).id(), "findAll is newest first");
        });

        test("AccountDAO.insert rejects a duplicate email", () -> {
            Env e = new Env();
            e.customer("same@example.com");
            try {
                e.db.accounts.insert(new Account("X", "same@example.com", "h", Role.CUSTOMER));
                throw new AssertionError("duplicate email must be rejected");
            } catch (DuplicateRecordException ex) {
                eq("email", ex.field(), "field name");
            }
        });

        test("ImportDAO.nextNumber never repeats", () -> {
            Env e = new Env();
            int a = e.db.imports.nextNumber();
            int b = e.db.imports.nextNumber();
            eq(4, a, "seed has 3 receipts");
            eq(5, b, "increments");
        });
    }

    private static void statusTests() {
        test("admin walks an order pending -> confirmed -> shipping -> delivered; finished orders are locked", () -> {
            Env e = new Env();
            Account admin = e.admin();
            Account c = e.customer("flow@example.com");
            String id = e.place(c, "r1", line(6, "L", "Black", 1)).order().id();
            eq(OrderStatus.CONFIRMED, e.orders.updateStatus(admin, id, OrderStatus.CONFIRMED).status(), "confirmed");
            eq(OrderStatus.SHIPPING, e.orders.updateStatus(admin, id, OrderStatus.SHIPPING).status(), "shipping");
            eq(OrderStatus.DELIVERED, e.orders.updateStatus(admin, id, OrderStatus.DELIVERED).status(), "delivered");
            fails(Kind.CONFLICT, "Cannot change status", () -> e.orders.updateStatus(admin, id, OrderStatus.CANCELLED));
        });

        test("invalid jumps are rejected with the GUI message", () -> {
            Env e = new Env();
            Account admin = e.admin();
            String id = e.place(e.customer("jump@example.com"), "r1", line(6, "L", "Black", 1)).order().id();
            fails(Kind.CONFLICT, "Cannot change status from \"Pending\" to \"Shipping\".",
                    () -> e.orders.updateStatus(admin, id, OrderStatus.SHIPPING));
            fails(Kind.NOT_FOUND, null, () -> e.orders.updateStatus(admin, "NM00000", OrderStatus.CONFIRMED));
        });

        test("admin cancel restores stock exactly once", () -> {
            Env e = new Env();
            Account admin = e.admin();
            int before = e.stockOf(6, "L");
            String id = e.place(e.customer("cx@example.com"), "r1", line(6, "L", "Black", 3)).order().id();
            eq(before - 3, e.stockOf(6, "L"), "deducted");
            e.orders.updateStatus(admin, id, OrderStatus.CONFIRMED);
            e.orders.updateStatus(admin, id, OrderStatus.CANCELLED);
            eq(before, e.stockOf(6, "L"), "restored");
            fails(Kind.CONFLICT, null, () -> e.orders.updateStatus(admin, id, OrderStatus.CANCELLED));
            eq(before, e.stockOf(6, "L"), "not restored a second time");
        });

        test("customer can cancel own pending order (stock restored) but not after it is confirmed", () -> {
            Env e = new Env();
            Account c = e.customer("own@example.com");
            int before = e.stockOf(1, "S");
            String id = e.place(c, "r1", line(1, "S", "Cream", 2)).order().id();
            eq(OrderStatus.CANCELLED, e.orders.cancelMyOrder(c, id).status(), "cancelled");
            eq(before, e.stockOf(1, "S"), "restored");

            String id2 = e.place(c, "r2", line(1, "S", "Cream", 1)).order().id();
            e.orders.updateStatus(e.admin(), id2, OrderStatus.CONFIRMED);
            fails(Kind.CONFLICT, "only cancel an order while it is pending", () -> e.orders.cancelMyOrder(c, id2));
        });

        test("customer cannot cancel someone else's order (looks like 404)", () -> {
            Env e = new Env();
            Account a = e.customer("a2@example.com");
            Account b = e.customer("b2@example.com");
            String id = e.place(a, "r1", line(6, "L", "Black", 1)).order().id();
            fails(Kind.NOT_FOUND, null, () -> e.orders.cancelMyOrder(b, id));
            eq(OrderStatus.PENDING, e.orders.getOrder(e.admin(), id).status(), "still pending");
        });

        test("admin list: seed orders + filter by status; customers only see their own", () -> {
            Env e = new Env();
            Account admin = e.admin();
            eq(5, e.orders.listAll(admin, null).size(), "5 seed orders");
            eq(1, e.orders.listAll(admin, OrderStatus.PENDING).size(), "1 pending seed order");
            Account c = e.customer("list@example.com");
            e.place(c, "r1", line(6, "L", "Black", 1));
            eq(6, e.orders.listAll(admin, null).size(), "now 6");
            eq("list@example.com", e.orders.listAll(admin, null).get(0).customerEmail(), "newest first");
            eq(1, e.orders.myOrders(c).size(), "customer sees only own order");
        });

        test("cancelling a seed order restores its stock across several products", () -> {
            Env e = new Env();
            int m1 = e.stockOf(1, "M"), l7 = e.stockOf(7, "L");
            e.orders.updateStatus(e.admin(), "NM48213", OrderStatus.CANCELLED); // 2x product1 M, 1x product7 L
            eq(m1 + 2, e.stockOf(1, "M"), "product 1 M");
            eq(l7 + 1, e.stockOf(7, "L"), "product 7 L");
        });
    }

    private static void stockTests() {
        test("overview returns every product and size", () -> {
            Env e = new Env();
            var s = e.stock.overview(e.admin());
            eq(8, s.size(), "8 products");
            eq(31, s.get(1).get("M"), "product 1 M");
            eq(0, s.get(2).get("XL"), "sold out");
        });

        test("import: stock increases, id IM004, newest first, zero sizes dropped", () -> {
            Env e = new Env();
            Account admin = e.admin();
            ImportRecord r = e.stock.importStock(admin,
                    new ImportRequest(2, Map.of("XL", 5, "S", 0), "  ACME Co ", 100000));
            eq("IM004", r.id(), "next receipt id");
            eq("ACME Co", r.supplier(), "supplier trimmed");
            eq(Map.of("XL", 5), r.qty(), "only non-zero sizes");
            eq(5, e.stockOf(2, "XL"), "stock increased");
            var history = e.stock.history(admin);
            eq(4, history.size(), "history grows");
            eq("IM004", history.get(0).id(), "newest first");
        });

        test("import: validation messages and admin-only", () -> {
            Env e = new Env();
            Account admin = e.admin();
            fails(Kind.BAD_REQUEST, "at least one size", () -> e.stock.importStock(admin, new ImportRequest(1, Map.of(), "S", 1000)));
            fails(Kind.BAD_REQUEST, "at least one size", () -> e.stock.importStock(admin, new ImportRequest(1, Map.of("M", 0), "S", 1000)));
            fails(Kind.BAD_REQUEST, "supplier", () -> e.stock.importStock(admin, new ImportRequest(1, Map.of("M", 1), "  ", 1000)));
            fails(Kind.BAD_REQUEST, "greater than 0", () -> e.stock.importStock(admin, new ImportRequest(1, Map.of("M", 1), "S", 0)));
            fails(Kind.BAD_REQUEST, "Invalid size", () -> e.stock.importStock(admin, new ImportRequest(1, Map.of("XXL", 1), "S", 1000)));
            fails(Kind.BAD_REQUEST, "0 or more", () -> e.stock.importStock(admin, new ImportRequest(1, Map.of("M", -3), "S", 1000)));
            fails(Kind.BAD_REQUEST, "Product not found", () -> e.stock.importStock(admin, new ImportRequest(99, Map.of("M", 1), "S", 1000)));
            fails(Kind.FORBIDDEN, null, () -> e.stock.importStock(e.customer("x@example.com"), new ImportRequest(1, Map.of("M", 1), "S", 1000)));
            eq(31, e.stockOf(1, "M"), "no stock change from rejected imports");
            eq(3, e.stock.history(admin).size(), "no receipt created");
        });

        test("concurrency: 10 simultaneous imports get 10 distinct receipt ids and add up correctly", () -> {
            Env e = new Env();
            Account admin = e.admin();
            int before = e.stockOf(1, "M");
            List<String> ids = java.util.Collections.synchronizedList(new ArrayList<>());
            runParallel(10, i -> {
                ids.add(e.stock.importStock(admin, new ImportRequest(1, Map.of("M", 2), "Acme", 1000)).id());
                return null;
            });
            eq(10, Set.copyOf(ids).size(), "unique ids");
            eq(before + 20, e.stockOf(1, "M"), "all imports counted");
        });
    }

    private static void jsonTests() {
        test("parse: nested structures, numbers, escapes, unicode", () -> {
            Object v = Json.parse("{\"a\":[1,-2,3.5,1e2,true,false,null],\"s\":\"x\\\"y\\\\z\\n\\u00e9 Nguyễn\",\"o\":{}}");
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) v;
            @SuppressWarnings("unchecked") List<Object> a = (List<Object>) m.get("a");
            eq(1L, a.get(0), "integer is Long");
            eq(-2L, a.get(1), "negative");
            eq(3.5, a.get(2), "fraction is Double");
            eq(100.0, a.get(3), "exponent is Double");
            eq(Boolean.TRUE, a.get(4), "true");
            eq(null, a.get(6), "null");
            eq("x\"y\\z\né Nguyễn", m.get("s"), "escapes");
        });

        test("parse: rejects malformed input", () -> {
            for (String bad : List.of("", "{", "[1,]", "{\"a\":}", "{'a':1}", "01", "1.", "\"abc", "{\"a\":1} x",
                    "[\"a\nb\"]", "nul", "-", "{\"a\" 1}", "[1 2]", "\"\\q\"", "\"\\u12\"")) {
                try {
                    Json.parse(bad);
                    throw new AssertionError("should have rejected: " + bad);
                } catch (Json.JsonException expected) {
                    // ok
                }
            }
            try {
                Json.parse("[".repeat(200) + "]".repeat(200));
                throw new AssertionError("deep nesting should be rejected");
            } catch (Json.JsonException expected) {
                // ok
            }
        });

        test("stringify round-trips tricky strings and escapes control characters", () -> {
            String tricky = "quote\" backslash\\ newline\n tab\t ctrl\u0001 vietnamese: Nguyễn Văn Ạ";
            String json = Json.stringify(Map.of("k", tricky));
            isTrue(json.contains("\\u0001"), "control char escaped: " + json);
            @SuppressWarnings("unchecked") Map<String, Object> back = (Map<String, Object>) Json.parse(json);
            eq(tricky, back.get("k"), "round trip");
            eq("[1,\"a\",null,true]", Json.stringify(java.util.Arrays.asList(1, "a", null, true)), "list");
        });
    }

    /* =============================== HTTP =============================== */

    private static void httpTests() throws Exception {
        Env e = new Env();
        e.accounts.ensureAdmin("Admin", "admin@noma.vn", "admin123");
        ApiServer server = new ApiServer(e.accounts, e.products, e.orders, e.stock,
                new ApiServer.Config("127.0.0.1", 0, Set.of("http://localhost:5173"), false));
        server.start();
        String base = "http://127.0.0.1:" + server.port();
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

        try {
            test("GET /api/health", () -> {
                var r = send(http, "GET", base + "/api/health", null, null);
                eq(200, r.statusCode(), "status");
                eq("ok", asMap(r.body()).get("status"), "body");
            });

            test("GET /api/products: 8 products with stock; filters work", () -> {
                var r = send(http, "GET", base + "/api/products", null, null);
                eq(200, r.statusCode(), "status");
                List<?> list = (List<?>) Json.parse(r.body());
                eq(8, list.size(), "count");
                isTrue(((Map<?, ?>) list.get(0)).containsKey("stock"), "stock present");
                var f = send(http, "GET", base + "/api/products?category=Pants&sort=desc&maxPrice=500000", null, null);
                List<?> filtered = (List<?>) Json.parse(f.body());
                eq(1, filtered.size(), "Pants under 500k");
                eq("Pleated Wide-Leg Trousers", ((Map<?, ?>) filtered.get(0)).get("name"), "which one");
                eq(400, send(http, "GET", base + "/api/products?maxPrice=abc", null, null).statusCode(), "bad number -> 400");
                eq(404, send(http, "GET", base + "/api/products/999", null, null).statusCode(), "unknown product");
                eq(404, send(http, "GET", base + "/api/products/abc", null, null).statusCode(), "non-numeric id");
            });

            test("CORS: preflight allowed for the GUI origin only", () -> {
                var ok = sendWithHeaders(http, "OPTIONS", base + "/api/orders", null,
                        Map.of("Origin", "http://localhost:5173", "Access-Control-Request-Method", "POST"));
                eq(204, ok.statusCode(), "preflight status");
                eq("http://localhost:5173", ok.headers().firstValue("Access-Control-Allow-Origin").orElse(null), "allow origin");
                isTrue(ok.headers().firstValue("Access-Control-Allow-Headers").orElse("").contains("Authorization"), "allow Authorization");
                var bad = sendWithHeaders(http, "OPTIONS", base + "/api/orders", null,
                        Map.of("Origin", "http://evil.example", "Access-Control-Request-Method", "POST"));
                eq(null, bad.headers().firstValue("Access-Control-Allow-Origin").orElse(null), "other origins get no CORS header");
            });

            test("customer flow over HTTP: register (UTF-8), me, quote, order, replay, list, cancel", () -> {
                var reg = send(http, "POST", base + "/api/auth/register", null,
                        "{\"name\":\"Nguyễn Văn A\",\"email\":\"http@example.com\",\"password\":\"secret123\"}");
                eq(201, reg.statusCode(), "register status: " + reg.body());
                String token = (String) asMap(reg.body()).get("token");

                var me = send(http, "GET", base + "/api/auth/me", token, null);
                eq("Nguyễn Văn A", asMap(me.body()).get("name"), "UTF-8 name round trip");
                eq("customer", asMap(me.body()).get("role"), "role");

                var quote = send(http, "POST", base + "/api/orders/quote", null,
                        "{\"lines\":[{\"productId\":1,\"size\":\"M\",\"color\":\"Cream\",\"qty\":2}]}");
                eq(200, quote.statusCode(), "quote status");
                eq(528000L, asMap(quote.body()).get("total"), "quote total");

                eq(401, send(http, "POST", base + "/api/orders", null, orderBody("rq-1")).statusCode(), "no token -> 401");
                var created = send(http, "POST", base + "/api/orders", token, orderBody("rq-1"));
                eq(201, created.statusCode(), "create status: " + created.body());
                Map<String, Object> order = asMap(created.body());
                eq("pending", order.get("status"), "status");
                eq(528000L, order.get("total"), "total");
                eq("http@example.com", ((Map<?, ?>) order.get("customer")).get("email"), "customer from token");
                var items = (List<?>) order.get("items");
                eq("Basic Cotton T-Shirt", ((Map<?, ?>) ((Map<?, ?>) items.get(0)).get("product")).get("name"), "item product shape");

                var replay = send(http, "POST", base + "/api/orders", token, orderBody("rq-1"));
                eq(200, replay.statusCode(), "replay returns 200");
                eq(order.get("id"), asMap(replay.body()).get("id"), "same order id");

                var mine = send(http, "GET", base + "/api/orders", token, null);
                eq(1, ((List<?>) Json.parse(mine.body())).size(), "one order listed");

                var cancel = send(http, "POST", base + "/api/orders/" + order.get("id") + "/cancel", token, null);
                eq(200, cancel.statusCode(), "cancel status: " + cancel.body());
                eq("cancelled", asMap(cancel.body()).get("status"), "cancelled");
                eq(409, send(http, "POST", base + "/api/orders/" + order.get("id") + "/cancel", token, null).statusCode(),
                        "cancelling twice -> 409");
            });

            test("admin flow over HTTP and permission checks", () -> {
                var login = send(http, "POST", base + "/api/auth/login", null, "{\"email\":\"admin@noma.vn\",\"password\":\"admin123\"}");
                eq(200, login.statusCode(), "admin login");
                String admin = (String) asMap(login.body()).get("token");
                var cust = send(http, "POST", base + "/api/auth/register", null,
                        "{\"name\":\"Cus\",\"email\":\"cus@example.com\",\"password\":\"secret123\"}");
                String customer = (String) asMap(cust.body()).get("token");

                eq(403, send(http, "GET", base + "/api/admin/orders", customer, null).statusCode(), "customer blocked from admin API");
                eq(401, send(http, "GET", base + "/api/admin/orders", null, null).statusCode(), "anonymous blocked");
                eq(401, send(http, "GET", base + "/api/admin/stock", "bogus", null).statusCode(), "bad token");

                var all = send(http, "GET", base + "/api/admin/orders", admin, null);
                isTrue(((List<?>) Json.parse(all.body())).size() >= 5, "admin sees orders");
                var pending = send(http, "GET", base + "/api/admin/orders?status=pending", admin, null);
                for (Object o : (List<?>) Json.parse(pending.body())) eq("pending", ((Map<?, ?>) o).get("status"), "filtered");
                eq(400, send(http, "GET", base + "/api/admin/orders?status=weird", admin, null).statusCode(), "bad filter");

                var patch = send(http, "PATCH", base + "/api/admin/orders/NM48213/status", admin, "{\"status\":\"confirmed\"}");
                eq(200, patch.statusCode(), "patch: " + patch.body());
                eq("confirmed", asMap(patch.body()).get("status"), "new status");
                eq(409, send(http, "PATCH", base + "/api/admin/orders/NM48213/status", admin, "{\"status\":\"delivered\"}").statusCode(),
                        "invalid transition");
                eq(400, send(http, "PATCH", base + "/api/admin/orders/NM48213/status", admin, "{\"status\":\"nope\"}").statusCode(),
                        "unknown status");

                var stock = send(http, "GET", base + "/api/admin/stock", admin, null);
                eq(31L, ((Map<?, ?>) asMap(stock.body()).get("1")).get("M") instanceof Long l ? l : -1L, "stock shape {id:{size:qty}}");

                var imp = send(http, "POST", base + "/api/admin/imports", admin,
                        "{\"productId\":2,\"qty\":{\"XL\":5},\"supplier\":\"ACME\",\"unitCost\":120000}");
                eq(201, imp.statusCode(), "import: " + imp.body());
                eq("IM004", asMap(imp.body()).get("id"), "receipt id");
                eq(400, send(http, "POST", base + "/api/admin/imports", admin,
                        "{\"productId\":2,\"qty\":{},\"supplier\":\"ACME\",\"unitCost\":120000}").statusCode(), "no quantity");
                eq(400, send(http, "POST", base + "/api/admin/imports", admin,
                        "{\"productId\":2,\"qty\":{\"XL\":1.5},\"supplier\":\"ACME\",\"unitCost\":120000}").statusCode(), "fractional qty");
                var hist = send(http, "GET", base + "/api/admin/imports", admin, null);
                eq("IM004", ((Map<?, ?>) ((List<?>) Json.parse(hist.body())).get(0)).get("id"), "history newest first");

                var out = send(http, "POST", base + "/api/auth/logout", admin, null);
                eq(200, out.statusCode(), "logout");
                eq(401, send(http, "GET", base + "/api/admin/orders", admin, null).statusCode(), "token dead after logout");
            });

            test("error handling: bad JSON, wrong types, unknown route, wrong method, huge body", () -> {
                eq(400, send(http, "POST", base + "/api/auth/login", null, "{not json").statusCode(), "invalid JSON");
                eq(400, send(http, "POST", base + "/api/auth/login", null, "[1,2]").statusCode(), "array instead of object");
                eq(400, send(http, "POST", base + "/api/auth/login", null, "").statusCode(), "empty body");
                eq(400, send(http, "POST", base + "/api/auth/login", null, "{\"email\":123}").statusCode(), "wrong field type");
                eq(401, send(http, "POST", base + "/api/auth/login", null, "{\"email\":\"x@y.co\",\"password\":\"wrongpass\"}").statusCode(), "bad credentials");
                eq(404, send(http, "GET", base + "/api/nope", null, null).statusCode(), "unknown route");
                eq(404, send(http, "GET", base + "/index.html", null, null).statusCode(), "non-api path");
                eq(405, send(http, "DELETE", base + "/api/products", null, null).statusCode(), "wrong method");
                String huge = "{\"name\":\"" + "a".repeat(1_000_100) + "\"}";
                eq(413, send(http, "POST", base + "/api/auth/register", null, huge).statusCode(), "body too large");
                var err = send(http, "GET", base + "/api/nope", null, null);
                isTrue(err.headers().firstValue("Content-Type").orElse("").contains("application/json"), "errors are JSON");
                isTrue(asMap(err.body()).containsKey("error"), "error field present");
            });
        } finally {
            server.stop();
        }
    }

    private static String orderBody(String requestId) {
        return "{\"requestId\":\"" + requestId + "\",\"pay\":\"cod\","
                + "\"lines\":[{\"productId\":1,\"size\":\"M\",\"color\":\"Cream\",\"qty\":2}],"
                + "\"shipping\":{\"name\":\"An\",\"phone\":\"0901234567\",\"email\":\"\",\"address\":\"12 Le Loi\","
                + "\"district\":\"District 1\",\"city\":\"Ho Chi Minh City\"}}";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static HttpResponse<String> send(HttpClient http, String method, String url, String token, String body) throws Exception {
        return sendWithHeaders(http, method, url, body, token == null ? Map.of() : Map.of("Authorization", "Bearer " + token));
    }

    private static HttpResponse<String> sendWithHeaders(HttpClient http, String method, String url, String body,
                                                        Map<String, String> headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20));
        headers.forEach(b::header);
        if (body != null) b.header("Content-Type", "application/json");
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    /* =============================== concurrency helper =============================== */

    /** Chạy `count` tác vụ cùng lúc (xuất phát cùng một thời điểm); ném lại lỗi bất ngờ nếu có. */
    private static void runParallel(int count, java.util.function.IntFunction<Object> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            CountDownLatch ready = new CountDownLatch(count);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                final int idx = i;
                Callable<Object> c = () -> {
                    ready.countDown();
                    go.await();
                    return task.apply(idx);
                };
                futures.add(pool.submit(c));
            }
            ready.await();
            go.countDown();
            for (Future<Object> f : futures) f.get();
        } finally {
            pool.shutdownNow();
        }
    }
}
