# Đối chiếu phần tài khoản và sản phẩm

Phần trích này đối chiếu công việc của Tuấn với mã tại [`dev` e0cb79d](https://github.com/AnhTuan100/stationery-store/commit/e0cb79d). Danh mục, sơ đồ và hướng dẫn dưới đây chỉ bao quát FR-01–04.

## D01 · Yêu cầu và tác nhân

| Yêu cầu | Hành vi được kiểm tra |
|---|---|
| FR-01 | Quản lý và nhân viên có thể đăng nhập, đăng xuất bằng tài khoản Salespoint. |
| FR-02 | Máy chủ kiểm tra vai trò. Quản lý được thao tác quản lý danh mục. Nhân viên có thể tra cứu nhưng bị từ chối khi mở hoặc gửi yêu cầu quản lý sản phẩm. |
| FR-03 | Hai vai trò tra cứu danh mục theo tên hoặc mã và mở chi tiết sản phẩm. |
| FR-04 | Quản lý thêm, sửa và ngừng bán. Giá là số nguyên dương bằng VND. Sản phẩm ngừng bán vẫn còn trong danh mục quản lý và giữ tồn kho, đơn cũ. |

## Use Case · Quản lý sản phẩm

| Mục | Nội dung |
|---|---|
| Tác nhân | Quản lý đăng nhập hợp lệ. |
| Thêm | Mở biểu mẫu, nhập tên, giá, danh mục, thương hiệu và đơn vị. Lưu hợp lệ tạo sản phẩm và tồn ban đầu bằng 0. |
| Sửa | Mở sản phẩm theo mã, cập nhật thông tin và lưu. Kiểm tra lại giá và dữ liệu nhập ở máy chủ. |
| Ngừng bán | Mở màn xác nhận, đối chiếu mã, xác nhận. Sản phẩm rời danh sách bán, tồn và đơn cũ vẫn có thể tra cứu. |
| Ngoại lệ | Thiếu quyền trả 403. Không tìm thấy mã trả 404. Dữ liệu sai báo cạnh trường. Gửi lặp cùng biểu mẫu thêm không tạo thêm dòng sản phẩm. |

```plantuml
@startuml
left to right direction
actor "Người dùng" as User
actor "Quản lý" as Manager
actor "Nhân viên" as Staff
User <|-- Manager
User <|-- Staff
User -- (Đăng nhập và đăng xuất)
User -- (Tra cứu sản phẩm)
Manager -- (Thêm sản phẩm)
Manager -- (Sửa sản phẩm)
Manager -- (Ngừng bán sản phẩm)
@enduml
```

## Sơ đồ lớp · Tài khoản và sản phẩm

```plantuml
@startuml
hide empty members
class LoginController
class SecurityConfiguration
class ProductController
class ProductService
class ProductDetails
class ProductCreationState
interface ProductDetailsRepository
interface "UserDetailsService" as UserDetailsService
interface Catalog <<Salespoint>>
interface UniqueInventory <<Salespoint>>
SecurityConfiguration --> UserDetailsService
ProductController --> ProductService
ProductController --> ProductCreationState
ProductService --> ProductDetailsRepository
ProductDetailsRepository ..> ProductDetails
ProductService --> Catalog
ProductService --> UniqueInventory
@enduml
```

[LoginController](../../src/main/java/com/stationery/store/account/LoginController.java) · [SecurityConfiguration](../../src/main/java/com/stationery/store/account/SecurityConfiguration.java) · [ProductController](../../src/main/java/com/stationery/store/product/ProductController.java) · [ProductService](../../src/main/java/com/stationery/store/product/ProductService.java)

## D05 · Hướng dẫn phần tài khoản và sản phẩm

1. Cài JDK 25, cấu hình `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và chạy Maven Wrapper theo [README](../../README.md). Dùng tài khoản Salespoint được cấp riêng.
2. Đăng nhập bằng vai trò quản lý, mở **Sản phẩm**, tìm theo tên hoặc mã, rồi trình diễn thêm, sửa và xác nhận ngừng bán.
3. Đăng xuất, đăng nhập bằng vai trò nhân viên, tra cứu danh mục và kiểm tra quyền truy cập trang thêm sản phẩm.
4. Dùng database riêng khi chạy trình diễn có ghi dữ liệu. Xem [kết quả kiểm thử](kiem-thu-fr01-fr04.md) và [ảnh giao diện](D07.md).
