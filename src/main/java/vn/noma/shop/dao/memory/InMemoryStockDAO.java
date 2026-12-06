package vn.noma.shop.dao.memory;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.noma.shop.dao.StockDAO;
import vn.noma.shop.model.StockChange;

public class InMemoryStockDAO implements StockDAO {
    private record Key(int productId, String size) {}

    private final Map<Integer, Map<String, Integer>> stock = new HashMap<>();

    public InMemoryStockDAO(Map<Integer, Map<String, Integer>> initial) {
        initial.forEach((pid, row) -> stock.put(pid, new LinkedHashMap<>(row)));
    }

    @Override
    public synchronized Map<Integer, Map<String, Integer>> findAll() {
        Map<Integer, Map<String, Integer>> copy = new LinkedHashMap<>();
        stock.forEach((pid, row) -> copy.put(pid, new LinkedHashMap<>(row)));
        return copy;
    }

    @Override
    public synchronized Map<String, Integer> findByProduct(int productId) {
        return new LinkedHashMap<>(stock.getOrDefault(productId, Map.of()));
    }

    @Override
    public synchronized boolean deductAll(List<StockChange> changes) {
        Map<Key, Integer> need = merge(changes);
        for (Map.Entry<Key, Integer> e : need.entrySet()) {
            int have = stock.getOrDefault(e.getKey().productId(), Map.of()).getOrDefault(e.getKey().size(), 0);
            if (have < e.getValue()) return false; // không đổi gì cả
        }
        need.forEach((k, n) -> stock.get(k.productId()).merge(k.size(), -n, Integer::sum));
        return true;
    }

    @Override
    public synchronized void addAll(List<StockChange> changes) {
        merge(changes).forEach((k, n) ->
                stock.computeIfAbsent(k.productId(), x -> new LinkedHashMap<>()).merge(k.size(), n, Integer::sum));
    }

    private static Map<Key, Integer> merge(List<StockChange> changes) {
        Map<Key, Integer> sum = new LinkedHashMap<>();
        for (StockChange c : changes) {
            if (c.qty() <= 0) throw new IllegalArgumentException("Stock change must be positive");
            sum.merge(new Key(c.productId(), c.size()), c.qty(), Integer::sum);
        }
        return sum;
    }
}
