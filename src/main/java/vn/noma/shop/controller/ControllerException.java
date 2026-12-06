package vn.noma.shop.controller;

/**
 * Lỗi nghiệp vụ mà Controller báo cho tầng trên (GUI/HTTP). message là câu hiển thị được cho người dùng.
 * Tầng HTTP đổi kind -> mã trạng thái HTTP.
 */
public class ControllerException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public enum Kind {
        BAD_REQUEST(400), UNAUTHORIZED(401), FORBIDDEN(403), NOT_FOUND(404), METHOD_NOT_ALLOWED(405),
        CONFLICT(409), PAYLOAD_TOO_LARGE(413), TOO_MANY_REQUESTS(429);

        private final int status;

        Kind(int status) {
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    private final Kind kind;

    public ControllerException(Kind kind, String message) {
        super(message, null, false, false); // không cần stack trace cho lỗi nghiệp vụ
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public int status() {
        return kind.status();
    }

    public static ControllerException badRequest(String m) { return new ControllerException(Kind.BAD_REQUEST, m); }
    public static ControllerException unauthorized(String m) { return new ControllerException(Kind.UNAUTHORIZED, m); }
    public static ControllerException forbidden(String m) { return new ControllerException(Kind.FORBIDDEN, m); }
    public static ControllerException notFound(String m) { return new ControllerException(Kind.NOT_FOUND, m); }
    public static ControllerException conflict(String m) { return new ControllerException(Kind.CONFLICT, m); }
}
