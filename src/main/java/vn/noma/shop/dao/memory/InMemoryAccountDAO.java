package vn.noma.shop.dao.memory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import vn.noma.shop.dao.AccountDAO;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.model.Account;

public class InMemoryAccountDAO implements AccountDAO {
    private final Map<String, Account> byEmail = new ConcurrentHashMap<>();

    @Override
    public Optional<Account> findByEmail(String email) {
        return Optional.ofNullable(byEmail.get(email));
    }

    @Override
    public void insert(Account account) {
        if (byEmail.putIfAbsent(account.email(), account) != null) throw new DuplicateRecordException("email");
    }
}
