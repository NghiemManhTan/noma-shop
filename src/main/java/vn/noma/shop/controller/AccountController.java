package vn.noma.shop.controller;

import static vn.noma.shop.controller.ControllerException.*;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import vn.noma.shop.dao.AccountDAO;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.model.Account;
import vn.noma.shop.model.Role;

/**
 * Chức năng 5: đăng ký / đăng nhập + quản lý phiên (token).
 * - Mật khẩu được băm (PBKDF2), không lưu thô.
 * - Token là chuỗi ngẫu nhiên 256-bit giữ trong bộ nhớ server; hết hạn sau 8 giờ.
 * - Quyền (customer/admin) luôn lấy từ DB theo token, không tin gì từ GUI.
 * - Giới hạn đăng nhập sai: 5 lần / 5 phút cho mỗi email.
 */
public class AccountController {

    public record AuthResult(String token, Account account) {}

    private record Session(String email, Instant expiresAt) {}

    private static final Duration SESSION_TTL = Duration.ofHours(8);
    private static final int MAX_FAILURES = 5;
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(5);
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Dùng để vẫn tốn thời gian băm khi email không tồn tại (tránh dò email qua thời gian phản hồi). */
    private static final String DUMMY_HASH = PasswordHasher.hash("dummy-password-for-timing");

    private final AccountDAO accountDAO;
    private final Clock clock;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public AccountController(AccountDAO accountDAO) {
        this(accountDAO, Clock.systemUTC());
    }

    public AccountController(AccountDAO accountDAO, Clock clock) {
        this.accountDAO = accountDAO;
        this.clock = clock;
    }

    /** Đăng ký tài khoản khách hàng và đăng nhập luôn. */
    public AuthResult register(String name, String email, String password) {
        String cleanName = name == null ? "" : name.trim();
        String mail = normalizeEmail(email);
        if (cleanName.isEmpty()) throw badRequest("Please enter your full name.");
        if (cleanName.length() > 100) throw badRequest("Name is too long.");
        if (mail.length() > 254 || !EMAIL.matcher(mail).matches()) throw badRequest("Invalid email address.");
        if (password == null || password.length() < 6) throw badRequest("Password must be at least 6 characters.");
        if (password.length() > 128) throw badRequest("Password is too long.");

        Account account = new Account(cleanName, mail, PasswordHasher.hash(password), Role.CUSTOMER);
        try {
            accountDAO.insert(account);
        } catch (DuplicateRecordException e) {
            throw conflict("This email is already registered. Please log in.");
        }
        return new AuthResult(newSession(mail), account);
    }

    /** Đăng nhập. Thông báo lỗi chung cho cả "sai email" và "sai mật khẩu" để không lộ email nào đã đăng ký. */
    public AuthResult login(String email, String password) {
        String mail = normalizeEmail(email);
        checkNotLocked(mail);

        Optional<Account> found = accountDAO.findByEmail(mail);
        String storedHash = found.map(Account::passwordHash).orElse(DUMMY_HASH);
        boolean passwordOk = password != null && password.length() <= 128 && PasswordHasher.verify(password, storedHash);

        if (found.isEmpty() || !passwordOk) {
            recordFailure(mail);
            throw unauthorized("Incorrect email or password.");
        }
        failures.remove(mail);
        return new AuthResult(newSession(mail), found.get());
    }

    public void logout(String token) {
        if (token != null) sessions.remove(token);
    }

    /** Trả về tài khoản ứng với token hoặc ném 401. Tầng HTTP gọi hàm này cho mọi API cần đăng nhập. */
    public Account authenticate(String token) {
        if (token == null || token.isBlank()) throw unauthorized("Please log in.");
        Session s = sessions.get(token);
        if (s == null) throw unauthorized("Your session has expired. Please log in again.");
        if (!s.expiresAt().isAfter(clock.instant())) {
            sessions.remove(token);
            throw unauthorized("Your session has expired. Please log in again.");
        }
        Optional<Account> acc = accountDAO.findByEmail(s.email());
        if (acc.isEmpty()) {
            sessions.remove(token);
            throw unauthorized("Your session has expired. Please log in again.");
        }
        return acc.get();
    }

    /** Tạo tài khoản admin nếu chưa có (dùng lúc khởi động server). Không ghi đè nếu đã tồn tại. */
    public void ensureAdmin(String name, String email, String password) {
        String mail = normalizeEmail(email);
        if (accountDAO.findByEmail(mail).isPresent()) return;
        try {
            accountDAO.insert(new Account(name, mail, PasswordHasher.hash(password), Role.ADMIN));
        } catch (DuplicateRecordException ignored) {
            // có tiến trình khác vừa tạo xong
        }
    }

    /* ---------------- nội bộ ---------------- */

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private String newSession(String email) {
        Instant now = clock.instant();
        if (sessions.size() > 1000) sessions.values().removeIf(s -> !s.expiresAt().isAfter(now));
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        sessions.put(token, new Session(email, now.plus(SESSION_TTL)));
        return token;
    }

    private void checkNotLocked(String mail) {
        Deque<Instant> q = failures.get(mail);
        if (q == null) return;
        Instant cutoff = clock.instant().minus(FAILURE_WINDOW);
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) q.pollFirst();
            if (q.size() >= MAX_FAILURES) {
                throw new ControllerException(ControllerException.Kind.TOO_MANY_REQUESTS,
                        "Too many failed attempts. Please try again in a few minutes.");
            }
        }
    }

    private void recordFailure(String mail) {
        Instant now = clock.instant();
        if (failures.size() > 10_000) {
            Instant cutoff = now.minus(FAILURE_WINDOW);
            failures.values().removeIf(q -> {
                synchronized (q) {
                    return q.isEmpty() || q.peekLast().isBefore(cutoff);
                }
            });
        }
        Deque<Instant> q = failures.computeIfAbsent(mail, k -> new ArrayDeque<>());
        synchronized (q) {
            q.addLast(now);
        }
    }
}
