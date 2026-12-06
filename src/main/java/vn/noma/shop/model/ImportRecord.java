package vn.noma.shop.model;

import java.time.Instant;
import java.util.Map;

/** Phiếu nhập hàng. qty: size -> số lượng nhập. */
public record ImportRecord(String id, Instant createdAt, int productId, Map<String, Integer> qty, String supplier, long unitCost) {}
