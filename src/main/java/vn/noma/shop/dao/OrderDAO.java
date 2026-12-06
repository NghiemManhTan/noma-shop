package vn.noma.shop.dao;

import java.util.List;
import java.util.Optional;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderStatus;

public interface OrderDAO {
    /**
     * Lưu đơn + các dòng hàng (nên trong 1 transaction).
     * @throws DuplicateRecordException nếu trùng id hoặc trùng requestId (UNIQUE trong DB).
     */
    void insert(Order order);

    Optional<Order> findById(String id);

    Optional<Order> findByRequestId(String requestId);

    /** Tất cả đơn, mới nhất trước. */
    List<Order> findAll();

    /** Đơn của một khách (theo email), mới nhất trước. */
    List<Order> findByCustomerEmail(String email);

    /**
     * Đổi trạng thái có điều kiện: chỉ đổi khi trạng thái hiện tại đúng bằng expectedFrom.
     * Trả true nếu đã đổi, false nếu trạng thái đã bị người khác đổi trước.
     * Gợi ý SQL: UPDATE orders SET status = ? WHERE id = ? AND status = ?
     */
    boolean updateStatus(String id, OrderStatus expectedFrom, OrderStatus to);
}
