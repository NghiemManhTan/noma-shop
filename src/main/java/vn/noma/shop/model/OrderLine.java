package vn.noma.shop.model;

/** Một dòng GUI gửi lên khi đặt hàng. GUI chỉ gửi id + số lượng, KHÔNG gửi giá. */
public record OrderLine(int productId, String size, String color, int qty) {}
