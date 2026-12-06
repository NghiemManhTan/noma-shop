package vn.noma.shop.controller;

import static vn.noma.shop.controller.ControllerException.notFound;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.noma.shop.dao.ProductDAO;
import vn.noma.shop.dao.StockDAO;
import vn.noma.shop.model.Product;

/**
 * Chức năng 1, 2: xem / tìm kiếm / lọc / sắp xếp sản phẩm và xem chi tiết (kèm tồn kho theo size).
 * Quy tắc lọc giống GUI: category "All" hoặc trùng; giá <= maxPrice; (tên + " " + danh mục) chứa từ khóa.
 */
public class ProductController {

    /** Sản phẩm + tồn kho từng size (đủ mọi size của sản phẩm, thiếu thì là 0). */
    public record ProductView(Product product, Map<String, Integer> stock) {}

    /** Mọi trường đều tùy chọn (null = không lọc). sort: "asc" | "desc" | "new"/null (thứ tự mặc định). */
    public record Query(String category, String text, Long minPrice, Long maxPrice, String sort) {
        public static Query all() {
            return new Query(null, null, null, null, null);
        }
    }

    private final ProductDAO productDAO;
    private final StockDAO stockDAO;

    public ProductController(ProductDAO productDAO, StockDAO stockDAO) {
        this.productDAO = productDAO;
        this.stockDAO = stockDAO;
    }

    public List<ProductView> search(Query q) {
        Query query = q == null ? Query.all() : q;
        String needle = query.text() == null ? "" : query.text().trim().toLowerCase();
        boolean anyCategory = query.category() == null || query.category().isBlank() || query.category().equalsIgnoreCase("all");

        List<Product> list = productDAO.findAll().stream()
                .filter(p -> anyCategory || p.category().equalsIgnoreCase(query.category().trim()))
                .filter(p -> query.minPrice() == null || p.price() >= query.minPrice())
                .filter(p -> query.maxPrice() == null || p.price() <= query.maxPrice())
                .filter(p -> needle.isEmpty() || (p.name() + " " + p.category()).toLowerCase().contains(needle))
                .toList();

        if ("asc".equals(query.sort())) {
            list = list.stream().sorted(Comparator.comparingLong(Product::price)).toList();
        } else if ("desc".equals(query.sort())) {
            list = list.stream().sorted(Comparator.comparingLong(Product::price).reversed()).toList();
        }

        Map<Integer, Map<String, Integer>> allStock = stockDAO.findAll();
        return list.stream().map(p -> view(p, allStock.get(p.id()))).toList();
    }

    public ProductView get(int id) {
        Product p = productDAO.findById(id).orElseThrow(() -> notFound("Product not found."));
        return view(p, stockDAO.findByProduct(id));
    }

    /** Catalog theo id (dùng để dựng JSON chi tiết đơn hàng). */
    public Map<Integer, Product> catalog() {
        Map<Integer, Product> map = new LinkedHashMap<>();
        for (Product p : productDAO.findAll()) map.put(p.id(), p);
        return map;
    }

    private static ProductView view(Product p, Map<String, Integer> stock) {
        Map<String, Integer> bySize = new LinkedHashMap<>();
        for (String size : p.sizes()) bySize.put(size, stock == null ? 0 : stock.getOrDefault(size, 0));
        return new ProductView(p, bySize);
    }
}
