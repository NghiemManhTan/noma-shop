package vn.noma.shop.model;

/**
 * Một dòng đã lưu trong đơn hàng. Giá và tên được "chụp" tại thời điểm mua
 * (đổi giá sau này không làm đổi đơn cũ) -> tương ứng cột unit_price của bảng order_items.
 */
public record OrderItem(int productId, String productName, long unitPrice, String size, String color, int qty) {}
