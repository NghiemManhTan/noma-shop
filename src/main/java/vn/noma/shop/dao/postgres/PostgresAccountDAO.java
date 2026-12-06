package vn.noma.shop.dao.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import vn.noma.shop.dao.AccountDAO;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.Role;

/** JDBC/PostgreSQL implementation of {@link AccountDAO}. */
public final class PostgresAccountDAO implements AccountDAO {
    private static final String SELECT_BY_EMAIL =
            "SELECT name, email, password_hash, role FROM accounts WHERE email = ?";
    private static final String INSERT_ACCOUNT =
            "INSERT INTO accounts (email, name, password_hash, role) VALUES (?, ?, ?, ?)";

    private final PostgresDatabase db;

    public PostgresAccountDAO(PostgresDatabase db) {
        this.db = db;
    }

    @Override
    public Optional<Account> findByEmail(String email) {
        if (email == null) return Optional.empty();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_EMAIL)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Account(
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getString("password_hash"),
                        Role.valueOf(rs.getString("role").toUpperCase(Locale.ROOT))));
            }
        } catch (SQLException e) {
            throw PostgresDatabase.sqlError("finding account by email", e);
        }
    }

    @Override
    public void insert(Account account) {
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_ACCOUNT)) {
            ps.setString(1, account.email());
            ps.setString(2, account.name());
            ps.setString(3, account.passwordHash());
            ps.setString(4, account.role().code());
            ps.executeUpdate();
        } catch (SQLException e) {
            if (PostgresDatabase.isUniqueViolation(e)) {
                throw new DuplicateRecordException("email");
            }
            throw PostgresDatabase.sqlError("inserting account", e);
        }
    }
}
