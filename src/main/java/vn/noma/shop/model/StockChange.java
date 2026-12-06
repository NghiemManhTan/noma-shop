package vn.noma.shop.model;

/** Thay đổi tồn kho của (sản phẩm, size). qty luôn là số dương; hướng (trừ/cộng) do method DAO quyết định. */
public record StockChange(int productId, String size, int qty) {}
