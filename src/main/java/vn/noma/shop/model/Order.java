package vn.noma.shop.model;

import java.time.Instant;
import java.util.List;

/**
 * Đơn hàng. total = tổng tiền hàng + phí ship, do Controller tính (không lấy từ GUI).
 * requestId là khóa chống đặt trùng (idempotency).
 */
public record Order(
        String id,
        Instant createdAt,
        List<OrderItem> items,
        long total,
        String pay,
        OrderStatus status,
        String customerName,
        String customerEmail,
        Shipping shipping,
        String requestId) {

    public Order withStatus(OrderStatus newStatus) {
        return new Order(id, createdAt, items, total, pay, newStatus, customerName, customerEmail, shipping, requestId);
    }
}
