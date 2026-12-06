package vn.noma.shop.dao;

import java.util.List;
import vn.noma.shop.model.ImportRecord;

public interface ImportDAO {
    void insert(ImportRecord record);

    /** Lịch sử nhập hàng, mới nhất trước. */
    List<ImportRecord> findAll();

    /** Số thứ tự kế tiếp cho mã phiếu (1, 2, 3...). Không được trả trùng khi gọi song song (dùng SEQUENCE). */
    int nextNumber();
}
