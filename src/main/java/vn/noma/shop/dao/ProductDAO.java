package vn.noma.shop.dao;

import java.util.List;
import java.util.Optional;
import vn.noma.shop.model.Product;

public interface ProductDAO {
    /** Toàn bộ sản phẩm, sắp xếp theo id tăng dần. */
    List<Product> findAll();

    Optional<Product> findById(int id);
}
