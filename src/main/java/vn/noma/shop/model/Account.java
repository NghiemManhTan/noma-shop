package vn.noma.shop.model;

/**
 * Tài khoản. passwordHash là chuỗi băm (KHÔNG BAO GIỜ lưu mật khẩu thô).
 * email luôn ở dạng chữ thường, đã trim.
 */
public record Account(String name, String email, String passwordHash, Role role) {}
