package vn.noma.shop.model;

import java.util.List;

/**
 * Sản phẩm trong catalog. Giá tính bằng VND.
 * oldPrice có thể null (không giảm giá).
 */
public record Product(
        int id,
        String name,
        String category,
        long price,
        Long oldPrice,
        String color,
        List<Color> colors,
        List<String> sizes,
        String description,
        boolean isNew) {}
