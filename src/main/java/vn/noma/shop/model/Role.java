package vn.noma.shop.model;

import java.util.Locale;

public enum Role {
    CUSTOMER, ADMIN;

    /** Giá trị trả cho GUI: "customer" / "admin". */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
