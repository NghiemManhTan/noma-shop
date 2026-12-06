package vn.noma.shop.dao.memory;

import java.util.List;
import java.util.Optional;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.model.Product;

/** Bản DAO lưu trong bộ nhớ để chạy/test khi chưa có PostgreSQL. Bạn Database thay bằng bản JDBC. */
public class InMemoryProductDAO implements ProductDAO {
    private final List<Product> products;

    public InMemoryProductDAO(List<Product> products) {
        this.products = List.copyOf(products);
    }

    @Override
    public List<Product> findAll() {
        return products;
    }

    @Override
    public Optional<Product> findById(int id) {
        return products.stream().filter(p -> p.id() == id).findFirst();
    }
}
