# Hợp đồng giữa Controller và Database

Controller chỉ biết 5 interface trong `src/main/java/vn/noma/shop/dao/`. Bạn Database viết các class JDBC/PostgreSQL implement chúng
(SQL tự viết, **không dùng ORM**), rồi đổi các dòng khởi tạo trong `Main.java`. Bản trong bộ nhớ (`dao/memory`) là mẫu hành vi chuẩn.

## Điều bắt buộc (Controller dựa vào các điều này để đúng)

| Interface.method | Yêu cầu |
|---|---|
| `StockDAO.deductAll` | **Tất cả hoặc không gì cả**, an toàn khi chạy song song. Mỗi dòng: `UPDATE stock SET qty = qty - ? WHERE product_id = ? AND size = ? AND qty >= ?`; nếu có dòng ảnh hưởng ≠ 1 thì `ROLLBACK` và trả `false`. Cùng (product,size) lặp lại trong một lệnh phải được cộng dồn. |
| `StockDAO.addAll` | Cộng kho; chưa có dòng (product,size) thì tạo (`INSERT ... ON CONFLICT (product_id,size) DO UPDATE SET qty = stock.qty + EXCLUDED.qty`). |
| `OrderDAO.insert` | Lưu `orders` + `order_items` trong **một transaction**. `UNIQUE(id)` và `UNIQUE(request_id)`; vi phạm (SQLState `23505`) thì ném `DuplicateRecordException("id" / "request_id")`. |
| `OrderDAO.updateStatus` | Đổi có điều kiện: `UPDATE orders SET status=? WHERE id=? AND status=?`, trả `true` nếu 1 dòng bị đổi. |
| `OrderDAO.findAll / findByCustomerEmail` | Mới nhất trước (`ORDER BY created_at DESC`). |
| `AccountDAO.insert` | `UNIQUE(email)`; trùng thì ném `DuplicateRecordException("email")`. Email đã chuẩn hóa chữ thường. |
| `ImportDAO.nextNumber` | Dùng `SEQUENCE` (không `COUNT(*)+1`) để không trùng khi nhiều admin nhập cùng lúc. |
| `ImportDAO.findAll` | Mới nhất trước. |

## Gợi ý bảng

```
products(id PK, name, category, price, old_price NULL, color, description, is_new)
product_colors(product_id FK, name, hex)         product_sizes(product_id FK, size)
stock(product_id FK, size, qty CHECK (qty >= 0), PRIMARY KEY(product_id, size))
accounts(email PK, name, password_hash, role)
orders(id PK, request_id UNIQUE, created_at, total, pay, status,
       customer_name, customer_email, ship_name, ship_phone, ship_email, ship_address, ship_district, ship_city)
order_items(order_id FK, product_id, product_name, unit_price, size, color, qty)   -- giá chụp lúc mua
imports(id PK, created_at, product_id, supplier, unit_cost)   import_items(import_id FK, size, qty)
```
`CHECK (qty >= 0)` là lớp bảo vệ cuối cùng chống bán âm kho.

## Kiểm tra bản JDBC của bạn
Section "DAO contract" trong `src/test/java/vn/noma/shop/ControllerTests.java` kiểm tra đúng các hành vi trên (all-or-nothing, so sánh-và-đổi, UNIQUE...). Hãy chạy lại với DAO của bạn bằng cách thay `InMemoryDatabase.seeded()` trong `Env` bằng DAO JDBC đã nạp dữ liệu mẫu giống `SeedData`.
