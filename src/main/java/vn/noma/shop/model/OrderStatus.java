package vn.noma.shop.model;

import java.util.Locale;

/** Trạng thái đơn hàng. Luồng hợp lệ: pending -> confirmed -> shipping -> delivered; hủy được khi pending/confirmed. */
public enum OrderStatus {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    SHIPPING("Shipping"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** "pending", "confirmed", ... (dùng trong JSON và cột status của DB). */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Trả null nếu code không hợp lệ. */
    public static OrderStatus fromCode(String code) {
        if (code == null) return null;
        for (OrderStatus s : values()) {
            if (s.code().equals(code.trim().toLowerCase(Locale.ROOT))) return s;
        }
        return null;
    }

    /** Có được phép chuyển từ trạng thái này sang trạng thái {@code to} không. */
    public boolean canGoTo(OrderStatus to) {
        return switch (this) {
            case PENDING -> to == CONFIRMED || to == CANCELLED;
            case CONFIRMED -> to == SHIPPING || to == CANCELLED;
            case SHIPPING -> to == DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }
}
