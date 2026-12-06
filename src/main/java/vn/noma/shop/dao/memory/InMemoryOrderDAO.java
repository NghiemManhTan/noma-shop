package vn.noma.shop.dao.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import vn.noma.shop.dao.DuplicateRecordException;
import vn.noma.shop.dao.OrderDAO;
import vn.noma.shop.model.Order;
import vn.noma.shop.model.OrderStatus;

public class InMemoryOrderDAO implements OrderDAO {
    /** Mới nhất ở đầu danh sách. */
    private final List<Order> orders = new ArrayList<>();

    @Override
    public synchronized void insert(Order order) {
        for (Order o : orders) {
            if (o.id().equals(order.id())) throw new DuplicateRecordException("id");
            if (o.requestId() != null && o.requestId().equals(order.requestId())) throw new DuplicateRecordException("request_id");
        }
        orders.add(0, order);
    }

    @Override
    public synchronized Optional<Order> findById(String id) {
        return orders.stream().filter(o -> o.id().equals(id)).findFirst();
    }

    @Override
    public synchronized Optional<Order> findByRequestId(String requestId) {
        return orders.stream().filter(o -> requestId.equals(o.requestId())).findFirst();
    }

    @Override
    public synchronized List<Order> findAll() {
        return List.copyOf(orders);
    }

    @Override
    public synchronized List<Order> findByCustomerEmail(String email) {
        return orders.stream().filter(o -> o.customerEmail().equals(email)).toList();
    }

    @Override
    public synchronized boolean updateStatus(String id, OrderStatus expectedFrom, OrderStatus to) {
        for (int i = 0; i < orders.size(); i++) {
            Order o = orders.get(i);
            if (o.id().equals(id)) {
                if (o.status() != expectedFrom) return false;
                orders.set(i, o.withStatus(to));
                return true;
            }
        }
        return false;
    }
}
