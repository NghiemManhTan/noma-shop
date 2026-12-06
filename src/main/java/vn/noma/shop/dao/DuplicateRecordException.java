package vn.noma.shop.dao;

/**
 * Ném ra khi INSERT vi phạm ràng buộc duy nhất (trùng email, trùng mã đơn, trùng requestId).
 * Với JDBC/PostgreSQL: bắt SQLException có SQLState "23505" rồi ném lại exception này.
 */
public class DuplicateRecordException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String field;

    public DuplicateRecordException(String field) {
        super("Duplicate value for " + field);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
