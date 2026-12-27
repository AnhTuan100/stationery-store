# Kết quả kiểm thử FR-01–04

Bản kiểm thử là commit [`e0cb79d`](https://github.com/AnhTuan100/stationery-store/commit/e0cb79d). Chạy Chromium với hai tài khoản thử và PostgreSQL cục bộ riêng để kiểm tra giao diện. Các bài Maven tích hợp dùng schema riêng trong PostgreSQL thử nghiệm.

## Kiểm thử trên trình duyệt

| Phạm vi | Kết quả quan sát |
|---|---|
| FR-01 | Đăng nhập thành công bằng hai vai trò và được chuyển về Tổng quan. |
| FR-02 | Nhân viên mở trang thêm sản phẩm nhận HTTP 403. |
| FR-03 | Nhân viên tìm theo tiền tố mã và mở được chi tiết đúng sản phẩm. |
| FR-04 | Quản lý tạo sản phẩm giá 5.000 ₫, sửa thành 7.500 ₫, rồi xác nhận ngừng bán. Giá mới xuất hiện trong danh mục. Sau khi ngừng bán, sản phẩm vẫn có trong danh mục với trạng thái Ngừng bán và không xuất hiện khi nhân viên tìm trên màn Bán hàng. |

[Xem ảnh từng bước](D07.md)

## Kiểm thử Maven

```powershell
.\mvnw.cmd -o "-Dtest=SecurityConfigurationTest,ProductControllerTest,ProductServiceTest,OrderPostgresIntegrationTest" test
```

**35 ca đạt, 0 lỗi, 0 bỏ qua.** Cấu hình PostgreSQL riêng bằng nhóm biến `ORDER_TEST_DB_` theo [README](../../README.md).

| Lớp kiểm thử | Số ca đạt | Minh chứng liên quan |
|---|---:|---|
| [SecurityConfigurationTest](../../src/test/java/com/stationery/store/account/SecurityConfigurationTest.java) | 3 | Đăng nhập và đăng xuất, yêu cầu xác thực trước khi xem kho, quyền nhập kho. |
| [ProductControllerTest](../../src/test/java/com/stationery/store/product/ProductControllerTest.java) | 8 | Tra cứu, phân quyền ở máy chủ, từ chối giá sai, 404 khi thiếu sản phẩm. |
| [ProductServiceTest](../../src/test/java/com/stationery/store/product/ProductServiceTest.java) | 8 | Danh mục, kiểm tra giá và giữ bản ghi sản phẩm khi ngừng bán. |
| [OrderPostgresIntegrationTest](../../src/test/java/com/stationery/store/order/OrderPostgresIntegrationTest.java) | 16 | Tìm sản phẩm theo mã rút gọn, từ chối bán mặt hàng đã ngừng bán và không giảm tồn, sửa đồng thời không mở bán lại, kiểm tra BUG-02 bằng hai POST đồng thời. |
