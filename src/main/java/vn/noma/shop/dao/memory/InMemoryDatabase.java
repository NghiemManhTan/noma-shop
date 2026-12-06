package vn.noma.shop.dao.memory;

import vn.noma.shop.dao.AccountDAO;
import vn.noma.shop.dao.ImportDAO;
import vn.noma.shop.dao.OrderDAO;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.dao.StockDAO;

/** Gom 5 DAO trong bộ nhớ (đã có dữ liệu mẫu giống GUI) để chạy demo và test không cần PostgreSQL. */
public final class InMemoryDatabase {
    public final ProductDAO products;
    public final StockDAO stock;
    public final OrderDAO orders;
    public final AccountDAO accounts;
    public final ImportDAO imports;

    private InMemoryDatabase(ProductDAO products, StockDAO stock, OrderDAO orders, AccountDAO accounts, ImportDAO imports) {
        this.products = products;
        this.stock = stock;
        this.orders = orders;
        this.accounts = accounts;
        this.imports = imports;
    }

    public static InMemoryDatabase seeded() {
        InMemoryOrderDAO orders = new InMemoryOrderDAO();
        // seedOrders() liệt kê mới nhất trước; chèn ngược để thứ tự cuối cùng giống GUI.
        var seedOrders = SeedData.orders();
        for (int i = seedOrders.size() - 1; i >= 0; i--) orders.insert(seedOrders.get(i));
        var seedImports = SeedData.imports();
        return new InMemoryDatabase(
                new InMemoryProductDAO(SeedData.products()),
                new InMemoryStockDAO(SeedData.stock()),
                orders,
                new InMemoryAccountDAO(),
                new InMemoryImportDAO(seedImports, seedImports.size()));
    }
}
