package vn.noma.shop.controller;

import vn.noma.shop.model.Account;
import vn.noma.shop.model.Role;

/** Kiểm tra quyền. Mọi method dành cho admin đều gọi requireAdmin (không tin GUI). */
final class Access {
    private Access() {}

    static void requireLoggedIn(Account actor) {
        if (actor == null) throw ControllerException.unauthorized("Please log in.");
    }

    static void requireAdmin(Account actor) {
        requireLoggedIn(actor);
        if (actor.role() != Role.ADMIN) throw ControllerException.forbidden("Admin access required.");
    }
}
