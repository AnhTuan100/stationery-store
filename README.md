# stationery-store

Đồ án quản lý cửa hàng văn phòng phẩm bằng Java 25, Spring Boot 4.1.1 và Salespoint 11.0.0. Giao diện dùng Spring MVC và Thymeleaf; dữ liệu lưu trong PostgreSQL trên Supabase.

Project đã tích hợp framework và cấu hình kết nối database. Tài khoản đăng nhập thuộc bảng User Accounts của Salespoint trong schema `app`, không phải người dùng Supabase Auth.

## Chuẩn bị

- Cài JDK 25 và kiểm tra bằng `java -version` và `javac -version`.
- Mở thư mục chứa `pom.xml` bằng IntelliJ IDEA hoặc terminal.
- Có quyền truy cập database Supabase và kết nối Internet để tải dependency, truy cập database.
- Maven Wrapper có sẵn trong project; không cần cài Maven riêng.

## Cấu hình Supabase

### Lưu cấu hình lâu dài trên Windows

1. Mở Start, tìm và chọn **Edit environment variables for your account**. Nếu mở cửa sổ System Properties, chọn **Environment Variables**.
2. Trong phần **User variables**, chọn **New** để thêm từng biến dưới đây. Nếu biến đã có, chọn **Edit** để cập nhật.

| Variable name | Variable value |
| --- | --- |
| `DB_URL` | `hỏi Tuấn` |
| `DB_USERNAME` | hỏi Tuấn |
| `DB_PASSWORD` | hỏi Tuấn |

3. Nhấn **OK** để lưu và đóng các cửa sổ cấu hình.
4. Đóng hoàn toàn rồi mở lại IDE để các tiến trình nhận biến môi trường mới. Nếu chạy IntelliJ từ ứng dụng quản lý IDE, cũng cần mở lại ứng dụng quản lý đó.

Các biến được lưu cho tài khoản Windows của bạn, vẫn còn sau khi khởi động lại máy. Mỗi thành viên cần cấu hình trên máy của mình. Các biến này có thể được các ứng dụng chạy dưới tài khoản đó đọc và không phải kho lưu mật khẩu được mã hóa.

## Làm việc nhóm

Clone repository, cấu hình biến môi trường trên máy của từng thành viên và tạo nhánh trước khi sửa. Không đưa thông tin đăng nhập vào commit.

Để đăng nhập, cần có tài khoản Salespoint được cấp vai trò `MANAGER` hoặc `STAFF` trong database. Hỏi người quản lý nhóm để nhận tài khoản; không ghi mật khẩu vào repository. Màn hình đăng nhập ở `/login`, đăng xuất qua nút **Đăng xuất** trong ứng dụng.
