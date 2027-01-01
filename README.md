# stationery-store

Ứng dụng quản lý cửa hàng văn phòng phẩm, dùng Java 25, Spring Boot 4.1.1, Salespoint 11.0.0, Spring MVC và Thymeleaf. Dữ liệu dùng chung trong PostgreSQL trên Supabase, schema `app`. Thanh toán trong đồ án là mô phỏng.

## 1. Chuẩn bị trên máy mới

- Cài **JDK 25**, Git và IntelliJ IDEA nếu chạy bằng IDE.
- Có Internet để Maven Wrapper tải dependency và ứng dụng truy cập Supabase. Không cần cài Maven hay PostgreSQL riêng khi dùng database chung.
- Nhận `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và tài khoản ứng dụng từ người quản lý nhóm qua kênh riêng. Tài khoản ứng dụng là User Accounts của Salespoint, khác Supabase Auth và tài khoản kết nối database.

Clone bản tích hợp của nhóm:

```powershell
git clone https://github.com/AnhTuan100/stationery-store.git
cd stationery-store
git switch dev
java -version
javac -version
.\mvnw.cmd -version
```

Cả Java và Maven phải báo Java **25**. Nếu máy có nhiều JDK, chỉnh `JAVA_HOME` và `Path` về JDK 25 rồi mở terminal mới. Khi sửa code, tạo hoặc chuyển sang nhánh cá nhân trước; không sửa trực tiếp trên `dev` hay `main`.

## 2. Cấu hình database

Trên Windows, tìm **Edit environment variables for your account**, thêm ba biến trong **User variables**:

| Biến | Giá trị |
| --- | --- |
| `DB_URL` | JDBC URL do nhóm cung cấp, bắt đầu bằng `jdbc:postgresql://` |
| `DB_USERNAME` | Tên người dùng kết nối database do nhóm cung cấp |
| `DB_PASSWORD` | Mật khẩu database do nhóm cung cấp |

Đóng hoàn toàn và mở lại terminal/IntelliJ sau khi lưu. Nếu mở IntelliJ từ Toolbox, cũng mở lại Toolbox. Các biến này tồn tại sau khi khởi động lại máy nhưng không phải kho mật khẩu được mã hóa.

Project **không tự đọc file `.env`**. Không ghi credential vào source, README, ảnh minh chứng hay commit. Có thể kiểm tra biến đã tồn tại trong terminal mà không in giá trị:

```powershell
'DB_URL','DB_USERNAME','DB_PASSWORD' | ForEach-Object {
    "$_ configured: " + (-not [string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($_)))
}
```

Dùng đúng database/schema nhóm đã chuẩn bị. Các lệnh chạy bên dưới dùng `ddl-auto=validate` để kiểm tra cấu trúc có sẵn, không tự cập nhật schema. Không đổi sang `create`, `create-drop`, reset database hay chạy script dữ liệu mẫu trên database chung. Nếu thiếu bảng/cột, trao đổi với nhóm để xử lý schema riêng. Cấu hình mặc định là `validate`. Nếu tự chuẩn bị database thử nghiệm mới, tạo schema `app` rồi chạy ứng dụng một lần với `--spring.jpa.hibernate.ddl-auto=update` trên database riêng đó để tạo bảng. Sau đó bỏ tham số này để quay lại `validate`. Tài khoản thử cần được cấp qua Salespoint.

## 3. Chạy bằng terminal

Trong thư mục chứa `pom.xml`:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.jpa.hibernate.ddl-auto=validate"
```

Đợi log có `Started StationeryStoreApplication`, mở [trang đăng nhập](http://localhost:8080/login). Đăng nhập bằng tài khoản nhóm đã cấp (`tuanmanager` cho vai trò `MANAGER`, `trangstaff` hoặc `nhustaff` cho vai trò `STAFF`); mật khẩu nhận riêng từ nhóm. Sau đăng nhập, ứng dụng mở dashboard theo vai trò. Nhấn **Ctrl+C** để dừng server.

Nếu cổng 8080 đang được dùng, chọn cổng 8081:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.jpa.hibernate.ddl-auto=validate --server.port=8081"
```

Khi đó mở [localhost:8081/login](http://localhost:8081/login). Chỉ chạy một bản ứng dụng khi không cần nhiều bản song song để tránh chiếm kết nối Supabase.

## 4. Bấm Run trong IntelliJ IDEA

1. Chọn **File → Open**, mở thư mục project hoặc `pom.xml`, chờ Maven tải xong dependency.
2. Trong **File → Project Structure → Project**, chọn **Project SDK: JDK 25**. Trong **Settings → Build, Execution, Deployment → Build Tools → Maven**, chọn Maven Wrapper và JDK 25 cho Maven Runner/Importer nếu IDE có các mục này.
3. Vào **Run → Edit Configurations → + → Application**, đặt tên `StationeryStoreApplication`, chọn module classpath của project và **Main class** là `com.stationery.store.StationeryStoreApplication`.
4. Đặt **Program arguments** là `--spring.jpa.hibernate.ddl-auto=validate` (nếu chưa thấy mục này, bật trong **Modify options**). Có thể thêm `--server.port=8081` nếu cổng mặc định đang bận.
5. Kiểm tra **JRE: JDK 25**, **Working directory** là thư mục chứa `pom.xml`. Nếu chưa dùng biến môi trường Windows, thêm ba biến database ở mục **Environment variables** của cấu hình Run; không chia sẻ file cấu hình chứa mật khẩu.
6. Bấm **Apply → Run**. Đợi thông báo `Started StationeryStoreApplication`, mở URL theo cổng đã chọn. Những lần sau chỉ cần chọn đúng cấu hình ở góc trên và bấm nút **Run** màu xanh; bấm **Stop** trước khi chạy bản khác cùng cổng.

## 5. Kiểm thử và đóng gói

Nhóm unit/MVC/security test không cần ghi dữ liệu Supabase:

```powershell
.\mvnw.cmd "-Dtest=*Test" test
```

Các kiểm thử tích hợp PostgreSQL cần môi trường riêng và được bỏ qua khi chưa bật cấu hình tương ứng. Kết quả có test bị bỏ qua không chứng minh các tình huống tích hợp đó đã chạy. Không cấu hình database chung làm database kiểm thử. Lệnh `test` không lọc còn có kiểm thử khởi động context cần cấu hình database.

Đóng gói kèm nhóm test trên và chạy JAR:

```powershell
.\mvnw.cmd "-Dtest=*Test" package
java -jar target/stationery-store-0.0.1-SNAPSHOT.jar --spring.jpa.hibernate.ddl-auto=validate
```

Dừng ứng dụng đang chạy từ JAR cũ trước khi đóng gói trên Windows. Lần đầu không dùng Maven `-o` vì dependency chưa có trong máy. Trên macOS/Linux thay `.\mvnw.cmd` bằng `./mvnw` và cấu hình biến môi trường theo hệ điều hành.

## 6. Kiểm tra sau khi chạy

- `MANAGER`: mở dashboard, sản phẩm, kho, cảnh báo tồn và báo cáo doanh thu; các trang phải lấy dữ liệu từ database chung.
- `STAFF`: mở dashboard của mình, bán hàng, kho và đơn hàng theo quyền; truy cập `/reports/revenue` phải bị từ chối.
- Tổng bán trên dashboard tính từ đơn đã hoàn tất trong ngày theo thời gian nghiệp vụ của server. STAFF chỉ thấy số bán của chính mình; MANAGER thấy toàn cửa hàng. Danh mục sản phẩm và tồn kho được dùng chung.
- Trang không có giao dịch phù hợp phải hiển thị trống hoặc 0, không tự tạo số liệu. Không nhập/bán hàng chỉ để kiểm tra server khởi động; mọi thao tác đó có thể ghi dữ liệu chung.

## 7. Lỗi thường gặp

| Hiện tượng | Kiểm tra |
| --- | --- |
| `release version 25 not supported` / `UnsupportedClassVersionError` | JDK của terminal, Maven và IntelliJ có cùng là 25 không |
| Không đọc được `DB_URL` hoặc lỗi placeholder | Ba biến đã cấu hình và tiến trình đã mở lại chưa; `.env` không được tự nạp |
| Kết nối database thất bại | Internet, JDBC URL và credential do nhóm cung cấp; không đưa giá trị mật khẩu vào ảnh lỗi |
| Supabase báo hết kết nối | Đóng các bản ứng dụng/IDE dư của mình; trao đổi với nhóm, không tăng pool tùy tiện. Mỗi bản ứng dụng hiện tối đa 3 kết nối |
| `Schema-validation` báo thiếu bảng/cột | Kiểm tra đúng database và schema `app`, liên hệ nhóm; không reset dữ liệu |
| Cổng đang được dùng | Dừng bản ứng dụng cũ của mình hoặc đổi `server.port`, mở đúng URL theo cổng |
| Đăng nhập thất bại / HTTP 403 | Dùng tài khoản Salespoint được cấp và đúng vai trò; không chèn mật khẩu văn bản thuần bằng SQL |
| Chuyển trang còn chậm | Kiểm tra kết nối Supabase và số ứng dụng đang chạy; dữ liệu được đọc từ DB mỗi yêu cầu, không có cache tồn kho dùng qua nhiều yêu cầu |
