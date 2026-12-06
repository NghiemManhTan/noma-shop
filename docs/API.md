# NOMA Controller – tài liệu API

Base URL mặc định: `http://127.0.0.1:8080/api` · Dữ liệu: JSON UTF-8 · Xác thực: header `Authorization: Bearer <token>` (token nhận từ đăng nhập/đăng ký).

Lỗi luôn có dạng `{"error": "thông báo hiển thị được cho người dùng"}` kèm mã HTTP:
`400` dữ liệu sai · `401` chưa đăng nhập/hết phiên · `403` không đủ quyền · `404` không tìm thấy · `405` sai method · `409` xung đột (hết hàng, sai trạng thái) · `413` body quá lớn · `429` đăng nhập sai quá nhiều · `500` lỗi server.

> **Nguyên tắc:** GUI chỉ gửi id, số lượng và dữ liệu form. **Không bao giờ gửi giá, phí ship, tổng tiền hay thông tin khách** – Controller tự tính/tự lấy từ DB và từ token.

## Tóm tắt

| # | Chức năng | Method + đường dẫn | Quyền |
|---|---|---|---|
| 5 | Đăng ký | `POST /auth/register` | công khai |
| 5 | Đăng nhập | `POST /auth/login` | công khai |
| 5 | Đăng xuất / thông tin tài khoản | `POST /auth/logout`, `GET /auth/me` | đã đăng nhập |
| 1 | Danh sách, tìm kiếm, lọc, sắp xếp | `GET /products?category=&q=&minPrice=&maxPrice=&sort=` | công khai |
| 2 | Chi tiết + tồn kho theo size | `GET /products/{id}` | công khai |
| 3 | Báo giá giỏ hàng | `POST /orders/quote` | công khai |
| 4 | Đặt hàng | `POST /orders` | đã đăng nhập |
| 6 | Đơn hàng của tôi | `GET /orders` | đã đăng nhập |
| 7 | Hủy đơn (khi còn pending) | `POST /orders/{id}/cancel` | chủ đơn |
| 8 | Quản lý đơn (admin) | `GET /admin/orders?status=`, `GET /admin/orders/{id}`, `PATCH /admin/orders/{id}/status` | admin |
| 9 | Tồn kho | `GET /admin/stock` | admin |
| 10 | Nhập hàng | `POST /admin/imports` | admin |
| 11 | Lịch sử nhập hàng | `GET /admin/imports` | admin |
| – | Kiểm tra server | `GET /health` | công khai |

## Chi tiết

### POST /auth/register · POST /auth/login
```json
// register
{ "name": "Nguyen An", "email": "an@example.com", "password": "secret123" }
// login
{ "email": "an@example.com", "password": "secret123" }
```
Trả về (`201` / `200`): `{ "token": "...", "user": { "name": "...", "email": "...", "role": "customer" } }`
Lưu `token` (sessionStorage/state) và gửi ở header `Authorization` cho các API cần đăng nhập. Token sống 8 giờ.
Đăng nhập sai báo chung "Incorrect email or password." (không cho biết email có tồn tại hay không). Sai 5 lần/5 phút sẽ bị khóa tạm (`429`).

### GET /products
Tham số tùy chọn: `category` (`All` hoặc tên danh mục), `q` (tìm trong tên + danh mục), `minPrice`, `maxPrice`, `sort` (`asc` | `desc` | `new`). Trả về mảng sản phẩm giống `Product` trong `data.ts`, kèm `stock`:
```json
{ "id": 5, "name": "Lightweight Bomber Jacket", "category": "Jackets", "price": 799000, "oldPrice": 990000,
  "color": "#3F4A3C", "colors": [{"name":"Moss","hex":"#3F4A3C"}], "sizes": ["S","M","L","XL"],
  "description": "...", "isNew": true, "stock": { "S": 4, "M": 8, "L": 8, "XL": 1 } }
```
`oldPrice` và `isNew` chỉ xuất hiện khi có. Màu **không** có tồn kho riêng (kho theo size).

### POST /orders/quote
```json
{ "lines": [ { "productId": 1, "size": "M", "color": "Cream", "qty": 2 } ] }
```
→ `{ "subtotal": 498000, "shipping": 30000, "total": 528000, "freeShipFrom": 500000, "shippingFee": 30000 }`

### POST /orders  (đặt hàng)
```json
{ "requestId": "1733370000000-k3j2h1",
  "pay": "cod",
  "lines": [ { "productId": 1, "size": "M", "color": "Cream", "qty": 2 } ],
  "shipping": { "name": "An", "phone": "0901234567", "email": "", "address": "12 Le Loi",
                "district": "District 1", "city": "Ho Chi Minh City" } }
```
- `pay`: `cod` | `bank` | `wallet`. Điện thoại dạng `0xxxxxxxxx` hoặc `+84xxxxxxxxx`.
- `requestId`: **tạo một lần khi mở trang thanh toán** (như GUI đang làm) và gửi lại y nguyên khi bấm lại/thử lại. Server trả lại đúng đơn cũ (HTTP `200`) thay vì tạo đơn thứ hai và không trừ kho lần nữa. Đơn mới trả `201`.
- Trả về một `Order` (hình dạng như `types.ts`: `id, date, items[{product,size,color,qty}], total, pay, status, customer, shipping, requestId`). `date` dạng `dd/MM/yyyy`, `status` là `pending|confirmed|shipping|delivered|cancelled`.
- Hết hàng: `409` với thông báo kiểu `"Basic Cotton T-Shirt" size M only 3 left in stock.`

### GET /orders · POST /orders/{id}/cancel
Danh sách đơn của chính người đăng nhập (mới nhất trước). Hủy chỉ được khi đơn còn `pending`, nếu không trả `409` "You can only cancel an order while it is pending." Hủy thành công sẽ hoàn kho.

### Admin
- `GET /admin/orders?status=pending` (bỏ `status` hoặc `all` = tất cả). `GET /admin/orders/{id}`.
- `PATCH /admin/orders/{id}/status` body `{ "status": "confirmed" }`. Luồng hợp lệ: `pending → confirmed → shipping → delivered`; `pending/confirmed → cancelled` (hoàn kho đúng 1 lần). Sai luồng: `409` `Cannot change status from "Pending" to "Delivered".`
- `GET /admin/stock` → `{ "1": { "S": 24, "M": 31, "L": 18, "XL": 9 }, "2": { ... } }` (giống kiểu `Stock` của GUI).
- `POST /admin/imports` body `{ "productId": 2, "qty": { "S": 10, "XL": 5 }, "supplier": "ACME", "unitCost": 120000 }` → `201` phiếu `{ id: "IM004", date, productId, qty, supplier, unitCost }`. Cần ít nhất một size có số lượng > 0, có nhà cung cấp, giá nhập > 0.
- `GET /admin/imports` → mảng phiếu, mới nhất trước.

## Gợi ý đổi bên GUI
1. Tạo `api.ts` bọc `fetch` (gắn `Authorization`, đọc `{error}` khi `!res.ok`).
2. Thay `controller.ts`/`data.ts`/`localStorage` bằng các lời gọi trên; giỏ hàng vẫn giữ ở state phía GUI.
3. Khi chạy dev, GUI ở `http://localhost:5173` đã được cho phép CORS mặc định; địa chỉ khác thì đặt `NOMA_CORS_ORIGIN`.
4. Thôi gửi `customer`, `total`, `price` trong body đặt hàng (server bỏ qua/không cần).
