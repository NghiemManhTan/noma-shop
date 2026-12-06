package vn.noma.shop.dao.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import vn.noma.shop.dao.ImportDAO;
import vn.noma.shop.model.ImportRecord;

public class InMemoryImportDAO implements ImportDAO {
    private final List<ImportRecord> records = new ArrayList<>(); // mới nhất ở đầu
    private final AtomicInteger sequence;

    public InMemoryImportDAO(List<ImportRecord> newestFirst, int lastNumber) {
        records.addAll(newestFirst);
        sequence = new AtomicInteger(lastNumber);
    }

    @Override
    public synchronized void insert(ImportRecord record) {
        records.add(0, record);
    }

    @Override
    public synchronized List<ImportRecord> findAll() {
        return List.copyOf(records);
    }

    @Override
    public int nextNumber() {
        return sequence.incrementAndGet();
    }
}
