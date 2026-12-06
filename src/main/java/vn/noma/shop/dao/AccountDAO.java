package vn.noma.shop.dao;

import java.util.Optional;
import vn.noma.shop.model.Account;

public interface AccountDAO {
    /** email đã được chuẩn hóa (trim, chữ thường). */
    Optional<Account> findByEmail(String email);

    /** @throws DuplicateRecordException nếu email đã tồn tại (UNIQUE). */
    void insert(Account account);
}
