package vn.noma.shop.http;

import static vn.noma.shop.controller.ControllerException.badRequest;
import static vn.noma.shop.controller.ControllerException.notFound;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import vn.noma.shop.controller.AccountController;
import vn.noma.shop.controller.AccountController.AuthResult;
import vn.noma.shop.controller.ControllerException;
import vn.noma.shop.controller.OrderController;
import vn.noma.shop.controller.OrderController.PlaceOrderRequest;
import vn.noma.shop.controller.OrderController.PlaceResult;
import vn.noma.shop.controller.ProductController;
import vn.noma.shop.controller.StockController;
import vn.noma.shop.controller.StockController.ImportRequest;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.OrderLine;
import vn.noma.shop.model.OrderStatus;
import vn.noma.shop.model.Shipping;

/**
 * Tầng HTTP: nhận request từ GUI (web), đổi JSON <-> đối tượng, gọi Controller, đổi kết quả/lỗi thành JSON.
 * KHÔNG chứa logic nghiệp vụ. Dùng com.sun.net.httpserver.HttpServer có sẵn trong JDK (không Spring Boot).
 * Danh sách API: xem docs/API.md.
 */
public class ApiServer {

    public record Config(String host, int port, Set<String> allowedOrigins, boolean accessLog) {}

    private static final int MAX_BODY_BYTES = 1_000_000;
    private static final Pattern ORDER_ID = Pattern.compile("^[A-Za-z0-9_-]{1,40}$");

    private record Response(int status, Object body) {
        static Response ok(Object body) { return new Response(200, body); }
        static Response created(Object body) { return new Response(201, body); }
    }

    private interface Handler {
        Response handle(Request r) throws Exception;
    }

    private record Route(String method, String[] pattern, Handler handler) {}

    /** Mọi thứ về một request mà handler cần. */
    private final class Request {
        final Map<String, String> params;
        final Map<String, String> query;
        final String rawBody;
        final String token;

        Request(Map<String, String> params, Map<String, String> query, String rawBody, String token) {
            this.params = params;
            this.query = query;
            this.rawBody = rawBody;
            this.token = token;
        }

        Body body() { return Body.parse(rawBody); }

        /** Bắt buộc đăng nhập (401 nếu không). Quyền admin do Controller kiểm tra (403). */
        Account auth() { return accounts.authenticate(token); }
    }

    private final AccountController accounts;
    private final ProductController products;
    private final OrderController orders;
    private final StockController stock;
    private final Config config;
    private final List<Route> routes = new ArrayList<>();
    private HttpServer server;
    private ExecutorService pool;

    public ApiServer(AccountController accounts, ProductController products, OrderController orders,
                     StockController stock, Config config) {
        this.accounts = accounts;
        this.products = products;
        this.orders = orders;
        this.stock = stock;
        this.config = config;
        registerRoutes();
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(config.host(), config.port()), 0);
        pool = Executors.newFixedThreadPool(16);
        server.setExecutor(pool);
        server.createContext("/", this::handle);
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(0);
        if (pool != null) pool.shutdownNow();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /* ============================== ROUTES ============================== */

    private void registerRoutes() {
        route("GET", "/api/health", r -> Response.ok(Map.of("status", "ok")));

        // ---- Tài khoản (chức năng 5)
        route("POST", "/api/auth/register", r -> {
            Body b = r.body();
            return Response.created(authJson(accounts.register(b.text("name"), b.text("email"), b.text("password"))));
        });
        route("POST", "/api/auth/login", r -> {
            Body b = r.body();
            return Response.ok(authJson(accounts.login(b.text("email"), b.text("password"))));
        });
        route("POST", "/api/auth/logout", r -> {
            accounts.logout(r.token);
            return Response.ok(Map.of("ok", true));
        });
        route("GET", "/api/auth/me", r -> Response.ok(ApiMapper.user(r.auth())));

        // ---- Sản phẩm (chức năng 1, 2)
        route("GET", "/api/products", r -> {
            ProductController.Query q = new ProductController.Query(
                    r.query.get("category"), r.query.get("q"),
                    optionalLong(r.query, "minPrice"), optionalLong(r.query, "maxPrice"), r.query.get("sort"));
            return Response.ok(products.search(q).stream().map(ApiMapper::productView).toList());
        });
        route("GET", "/api/products/{id}", r -> {
            int id;
            try {
                id = Integer.parseInt(r.params.get("id"));
            } catch (NumberFormatException e) {
                throw notFound("Product not found.");
            }
            return Response.ok(ApiMapper.productView(products.get(id)));
        });

        // ---- Giỏ hàng / đặt hàng / đơn của khách (chức năng 3, 4, 6, 7)
        route("POST", "/api/orders/quote", r -> {
            OrderController.Quote q = orders.quote(parseLines(r.body()));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("subtotal", q.subtotal());
            m.put("shipping", q.shipping());
            m.put("total", q.total());
            m.put("freeShipFrom", OrderController.FREE_SHIP_FROM);
            m.put("shippingFee", OrderController.SHIP_FEE);
            return Response.ok(m);
        });
        route("POST", "/api/orders", r -> {
            Account me = r.auth();
            Body b = r.body();
            Body s = b.object("shipping");
            Shipping shipping = new Shipping(s.text("name"), s.text("phone"), s.text("email"),
                    s.text("address"), s.text("district"), s.text("city"));
            PlaceResult result = orders.placeOrder(me,
                    new PlaceOrderRequest(b.text("requestId"), parseLines(b), b.text("pay"), shipping));
            Object json = ApiMapper.order(result.order(), products.catalog());
            return result.duplicate() ? Response.ok(json) : Response.created(json);
        });
        route("GET", "/api/orders", r ->
                Response.ok(ApiMapper.orders(orders.myOrders(r.auth()), products.catalog())));
        route("POST", "/api/orders/{id}/cancel", r ->
                Response.ok(ApiMapper.order(orders.cancelMyOrder(r.auth(), orderId(r)), products.catalog())));

        // ---- Admin: đơn hàng (chức năng 8)
        route("GET", "/api/admin/orders", r -> {
            Account admin = r.auth();
            String status = r.query.get("status");
            OrderStatus filter = null;
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase("all")) {
                filter = OrderStatus.fromCode(status);
                if (filter == null) throw badRequest("Invalid status.");
            }
            return Response.ok(ApiMapper.orders(orders.listAll(admin, filter), products.catalog()));
        });
        route("GET", "/api/admin/orders/{id}", r ->
                Response.ok(ApiMapper.order(orders.getOrder(r.auth(), orderId(r)), products.catalog())));
        route("PATCH", "/api/admin/orders/{id}/status", r -> {
            Account admin = r.auth();
            OrderStatus to = OrderStatus.fromCode(r.body().text("status"));
            if (to == null) throw badRequest("Invalid status.");
            return Response.ok(ApiMapper.order(orders.updateStatus(admin, orderId(r), to), products.catalog()));
        });

        // ---- Admin: tồn kho, nhập hàng, lịch sử nhập (chức năng 9, 10, 11)
        route("GET", "/api/admin/stock", r -> Response.ok(ApiMapper.stock(stock.overview(r.auth()))));
        route("POST", "/api/admin/imports", r -> {
            Account admin = r.auth();
            Body b = r.body();
            ImportRequest req = new ImportRequest(b.requireInt("productId"), b.intMap("qty"),
                    b.text("supplier"), b.requireLong("unitCost"));
            return Response.created(ApiMapper.importRecord(stock.importStock(admin, req)));
        });
        route("GET", "/api/admin/imports", r ->
                Response.ok(stock.history(r.auth()).stream().map(ApiMapper::importRecord).toList()));
    }

    private void route(String method, String path, Handler h) {
        routes.add(new Route(method, split(path), h));
    }

    private static String orderId(Request r) {
        String id = r.params.get("id");
        if (!ORDER_ID.matcher(id).matches()) throw notFound("Order not found.");
        return id;
    }

    private static List<OrderLine> parseLines(Body b) {
        List<OrderLine> lines = new ArrayList<>();
        for (Body l : b.objects("lines")) {
            lines.add(new OrderLine(l.requireInt("productId"), l.text("size"), l.text("color"), l.requireInt("qty")));
        }
        return lines;
    }

    private static Map<String, Object> authJson(AuthResult a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("token", a.token());
        m.put("user", ApiMapper.user(a.account()));
        return m;
    }

    private static Long optionalLong(Map<String, String> query, String key) {
        String v = query.get(key);
        if (v == null || v.isBlank()) return null;
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            throw badRequest("Query parameter '" + key + "' must be an integer.");
        }
    }

    /* ============================== DISPATCH ============================== */

    private void handle(HttpExchange ex) throws IOException {
        long start = System.nanoTime();
        int status = 500;
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getRawPath();
        try {
            applyCors(ex);
            if (method.equals("OPTIONS")) {
                status = 204;
                ex.sendResponseHeaders(204, -1);
                return;
            }
            Response r = dispatch(ex, method, path);
            status = r.status();
            send(ex, r.status(), r.body());
        } catch (ControllerException e) {
            status = e.status();
            send(ex, status, Map.of("error", e.getMessage()));
        } catch (Json.JsonException e) {
            status = 400;
            send(ex, status, Map.of("error", "Invalid JSON: " + e.getMessage()));
        } catch (Exception e) {
            status = 500;
            System.err.println("[ERROR] " + method + " " + path);
            e.printStackTrace();
            send(ex, status, Map.of("error", "Internal server error."));
        } finally {
            ex.close();
            if (config.accessLog()) {
                System.out.printf("%s %s -> %d (%d ms)%n", method, path, status, (System.nanoTime() - start) / 1_000_000);
            }
        }
    }

    private Response dispatch(HttpExchange ex, String method, String path) throws Exception {
        String[] segs = split(path);
        boolean pathMatched = false;
        for (Route route : routes) {
            Map<String, String> params = match(route.pattern(), segs);
            if (params == null) continue;
            pathMatched = true;
            if (!route.method().equals(method)) continue;
            String body = (method.equals("POST") || method.equals("PATCH") || method.equals("PUT")) ? readBody(ex) : "";
            Request req = new Request(params, parseQuery(ex.getRequestURI().getRawQuery()), body, bearerToken(ex));
            return route.handler().handle(req);
        }
        if (pathMatched) throw new ControllerException(ControllerException.Kind.METHOD_NOT_ALLOWED, "Method not allowed.");
        throw notFound("Not found.");
    }

    private static String[] split(String path) {
        String p = path == null ? "" : path;
        List<String> out = new ArrayList<>();
        for (String s : p.split("/")) if (!s.isEmpty()) out.add(s);
        return out.toArray(new String[0]);
    }

    /** Khớp đường dẫn với mẫu có {param}; trả null nếu không khớp. */
    private static Map<String, String> match(String[] pattern, String[] segs) {
        if (pattern.length != segs.length) return null;
        Map<String, String> params = new HashMap<>();
        for (int i = 0; i < pattern.length; i++) {
            String pt = pattern[i];
            if (pt.startsWith("{") && pt.endsWith("}")) {
                params.put(pt.substring(1, pt.length() - 1), URLDecoder.decode(segs[i], StandardCharsets.UTF_8));
            } else if (!pt.equals(segs[i])) {
                return null;
            }
        }
        return params;
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> q = new HashMap<>();
        if (raw == null || raw.isEmpty()) return q;
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            try {
                q.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                throw badRequest("Invalid query string.");
            }
        }
        return q;
    }

    private static String bearerToken(HttpExchange ex) {
        String h = ex.getRequestHeaders().getFirst("Authorization");
        if (h == null || h.length() < 8 || !h.regionMatches(true, 0, "Bearer ", 0, 7)) return null;
        return h.substring(7).trim();
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] data = in.readNBytes(MAX_BODY_BYTES + 1);
            if (data.length > MAX_BODY_BYTES) {
                throw new ControllerException(ControllerException.Kind.PAYLOAD_TOO_LARGE, "Request body is too large.");
            }
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private void applyCors(HttpExchange ex) {
        Headers h = ex.getResponseHeaders();
        h.add("Vary", "Origin");
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null) return;
        boolean any = config.allowedOrigins().contains("*");
        if (any || config.allowedOrigins().contains(origin)) {
            h.set("Access-Control-Allow-Origin", any ? "*" : origin);
            h.set("Access-Control-Allow-Methods", "GET, POST, PATCH, OPTIONS");
            h.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
            h.set("Access-Control-Max-Age", "600");
        }
    }

    private static void send(HttpExchange ex, int status, Object body) throws IOException {
        byte[] bytes = Json.stringify(body).getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        h.set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
