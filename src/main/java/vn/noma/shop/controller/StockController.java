package vn.noma.shop.controller;

import static vn.noma.shop.controller.ControllerException.badRequest;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.noma.shop.dao.ImportDAO;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.dao.StockDAO;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.ImportRecord;
import vn.noma.shop.model.Product;
import vn.noma.shop.model.StockChange;

/** Chức năng 9, 10, 11 (chỉ admin): xem tồn kho, nhập hàng, lịch sử nhập hàng. */
public class StockController {

    public static final int MAX_IMPORT_QTY_PER_SIZE = 1_000_000;
    public static final long MAX_UNIT_COST = 1_000_000_000L;

    /** qty: size -> số lượng nhập (số 0 sẽ bị bỏ qua). */
    public record ImportRequest(int productId, Map<String, Integer> qty, String supplier, long unitCost) {}

    private final StockDAO stockDAO;
    private final ProductDAO productDAO;
    private final ImportDAO importDAO;
    private final Clock clock;

    public StockController(StockDAO stockDAO, ProductDAO productDAO, ImportDAO importDAO) {
        this(stockDAO, productDAO, importDAO, Clock.systemUTC());
    }

    public StockController(StockDAO stockDAO, ProductDAO productDAO, ImportDAO importDAO, Clock clock) {
        this.stockDAO = stockDAO;
        this.productDAO = productDAO;
        this.importDAO = importDAO;
        this.clock = clock;
    }

    /** productId -> (size -> số lượng), đủ mọi sản phẩm và mọi size (thiếu thì là 0). */
    public Map<Integer, Map<String, Integer>> overview(Account actor) {
        Access.requireAdmin(actor);
        Map<Integer, Map<String, Integer>> all = stockDAO.findAll();
        Map<Integer, Map<String, Integer>> result = new LinkedHashMap<>();
        for (Product p : productDAO.findAll()) {
            Map<String, Integer> row = new LinkedHashMap<>();
            Map<String, Integer> have = all.get(p.id());
            for (String size : p.sizes()) row.put(size, have == null ? 0 : have.getOrDefault(size, 0));
            result.put(p.id(), row);
        }
        return result;
    }

    public ImportRecord importStock(Account actor, ImportRequest req) {
        Access.requireAdmin(actor);

        Product product = productDAO.findById(req.productId()).orElseThrow(() -> badRequest("Product not found."));
        Map<String, Integer> clean = new LinkedHashMap<>();
        long total = 0;
        // Giữ thứ tự size theo sản phẩm (S, M, L, XL) và bỏ các size có số lượng 0.
        Map<String, Integer> given = req.qty() == null ? Map.of() : req.qty();
        for (String size : given.keySet()) {
            if (!product.sizes().contains(size)) throw badRequest("Invalid size: " + size);
        }
        for (String size : product.sizes()) {
            Integer n = given.get(size);
            if (n == null || n == 0) continue;
            if (n < 0) throw badRequest("Quantities must be whole numbers of 0 or more.");
            if (n > MAX_IMPORT_QTY_PER_SIZE) throw badRequest("Quantity is too large.");
            clean.put(size, n);
            total += n;
        }
        if (total == 0) throw badRequest("Enter a quantity for at least one size.");

        String supplier = req.supplier() == null ? "" : req.supplier().trim();
        if (supplier.isEmpty()) throw badRequest("Please enter a supplier.");
        if (supplier.length() > 200) throw badRequest("Supplier name is too long.");
        if (req.unitCost() <= 0) throw badRequest("Unit cost must be greater than 0.");
        if (req.unitCost() > MAX_UNIT_COST) throw badRequest("Unit cost is too large.");

        List<StockChange> changes = new ArrayList<>();
        clean.forEach((size, n) -> changes.add(new StockChange(product.id(), size, n)));

        String id = "IM" + String.format("%03d", importDAO.nextNumber());
        ImportRecord record = new ImportRecord(id, clock.instant(), product.id(), java.util.Collections.unmodifiableMap(clean), supplier, req.unitCost());

        stockDAO.addAll(changes);
        try {
            importDAO.insert(record);
        } catch (RuntimeException e) {
            stockDAO.deductAll(changes); // hoàn tác cộng kho nếu không lưu được phiếu
            throw e;
        }
        return record;
    }

    /** Lịch sử nhập hàng, mới nhất trước. */
    public List<ImportRecord> history(Account actor) {
        Access.requireAdmin(actor);
        return importDAO.findAll();
    }
}
