package vn.noma.shop.dao;

import java.util.List;
import java.util.Map;
import vn.noma.shop.model.StockChange;

/**
 * Tồn kho theo (sản phẩm, size). Màu KHÔNG có tồn kho riêng.
 * YÊU CẦU CHO NGƯỜI LÀM DATABASE: deductAll phải là "tất cả hoặc không gì cả" và an toàn khi nhiều
 * request chạy song song (xem docs/DAO-CONTRACT.md).
 */
public interface StockDAO {
    /** productId -> (size -> số lượng). */
    Map<Integer, Map<String, Integer>> findAll();

    /** size -> số lượng của một sản phẩm (size chưa có dòng nào thì có thể vắng mặt). */
    Map<String, Integer> findByProduct(int productId);

    /**
     * Trừ kho nguyên tử: nếu MỌI dòng đủ hàng thì trừ hết và trả true;
     * nếu có dòng không đủ (hoặc không tồn tại) thì KHÔNG đổi gì cả và trả false.
     * Gợi ý SQL: UPDATE stock SET qty = qty - ? WHERE product_id = ? AND size = ? AND qty >= ?
     * (kiểm tra số dòng bị ảnh hưởng = 1, nếu không thì rollback cả transaction).
     */
    boolean deductAll(List<StockChange> changes);

    /** Cộng kho (nhập hàng, hoàn kho khi hủy đơn). Nếu chưa có dòng (product, size) thì tạo mới. */
    void addAll(List<StockChange> changes);
}
