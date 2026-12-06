package vn.noma.shop.model;

/** Thông tin giao hàng của một đơn. */
public record Shipping(String name, String phone, String email, String address, String district, String city) {}
