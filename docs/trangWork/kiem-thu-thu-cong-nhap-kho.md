# Kiểm thử thủ công phần Trang

Ngày 28/12/2026, phần Trang được kiểm tra trên PostgreSQL 17 riêng, ứng dụng cổng 8087, mã nguồn dev 390fe58. Đợt thủ công gồm TC-TR-01 đến TC-TR-20, đạt 20/20 ca. TC-TR-21 là ca hồi quy bổ sung sau khi sửa làm mới kho. Bộ unit/MVC/security có 70/70 ca đạt.

## Dữ liệu và thứ tự thực hiện

Dùng tài khoản MANAGER demo_manager và hai STAFF demo_trang, demo_staff của môi trường riêng. Tồn đầu đợt: bút bi 10, vở 9, giấy A4 0, thước 10, bút chì ngừng bán 3, bìa hồ sơ 17. Có hai đơn hoàn tất trong ngày, tổng 15.000 đồng. Kiểm tra TC-TR-06 sau TC-TR-04 và trước hai phiếu TC-TR-07. Thực hiện TC-TR-09 trước TC-TR-10; kiểm tra doanh thu trước TC-TR-19. Các ca tổng quan đối chiếu cả trước và sau TC-TR-19.

## Kịch bản và kết quả

### TC-TR-01. Nhập thêm hàng và lưu lịch sử

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-05, FR-06 |
| Test case ID | TC-TR-01 |
| Chức năng | Nhập hàng |
| Tiêu đề | Nhập thêm hàng và lưu lịch sử |
| Tiền điều kiện | Đăng nhập MANAGER; mở Kho hàng. Bút bi Thiên Long TL-027 có tồn 10. |
| Các bước test | 1. Chọn Bút bi Thiên Long TL-027 trong ô Sản phẩm.<br>2. Nhập Số lượng nhập là 3, ghi chú “Nhập bổ sung diễn tập”; bấm Ghi nhận nhập kho.<br>3. Kiểm tra tồn kho và Nhập hàng gần đây; mở Lịch sử nhập hàng rồi tải lại trang. |
| Dữ liệu test | Bút bi Thiên Long TL-027; số lượng 3; tồn trước 10. |
| Kết quả mong đợi | Thông báo nhập thành công; tồn tăng từ 10 lên 13. Có đúng một lượt nhập +3, ghi đúng người nhập, thời gian, ghi chú và tồn 10 → 13; tải lại vẫn thấy lượt nhập. |
| Kết quả thực tế | Bút bi TL-027 tồn 10→13 sau nhập 3; một lịch sử mới, demo_manager, 22:08; mở lịch sử vẫn còn dữ liệu. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-01-ton-truoc.png](minh-chung/kiem-thu-thu-cong/TC-TR-01-ton-truoc.png); [TC-TR-01-nhap-thanh-cong.png](minh-chung/kiem-thu-thu-cong/TC-TR-01-nhap-thanh-cong.png) |

### TC-TR-02. Từ chối số lượng không hợp lệ

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-06 |
| Test case ID | TC-TR-02 |
| Chức năng | Nhập hàng |
| Tiêu đề | Từ chối số lượng không hợp lệ |
| Tiền điều kiện | Đăng nhập MANAGER; Bút bi Thiên Long TL-027 có tồn 13; ghi lại lượt nhập gần nhất. |
| Các bước test | 1. Chọn bút bi; để trống Số lượng nhập rồi bấm Ghi nhận nhập kho.<br>2. Lần lượt nhập 0, -1 và 1.5; bấm Ghi nhận nhập kho sau từng giá trị.<br>3. Sau mỗi lần, đọc lỗi dưới ô số lượng và kiểm tra tồn, lịch sử gần nhất. |
| Dữ liệu test | Bốn lần thử: để trống; 0; -1; 1.5. Cùng sản phẩm, tồn trước 13. |
| Kết quả mong đợi | Cả bốn lần đều bị từ chối và có lỗi tiếng Việt dưới ô Số lượng nhập. Tồn vẫn 13, không có lượt nhập mới. |
| Kết quả thực tế | Bốn giá trị trống/0/−1/1.5 đều được ứng dụng báo lỗi tiếng Việt dưới ô số lượng; tồn bút bi giữ 13, không có lịch sử mới. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-02a-so-luong-trong.png](minh-chung/kiem-thu-thu-cong/TC-TR-02a-so-luong-trong.png); [TC-TR-02b-so-khong.png](minh-chung/kiem-thu-thu-cong/TC-TR-02b-so-khong.png); [TC-TR-02c-so-am.png](minh-chung/kiem-thu-thu-cong/TC-TR-02c-so-am.png); [TC-TR-02d-so-thap-phan.png](minh-chung/kiem-thu-thu-cong/TC-TR-02d-so-thap-phan.png) |

### TC-TR-03. Từ chối ghi chú vượt 500 ký tự ở máy chủ

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-06 |
| Test case ID | TC-TR-03 |
| Chức năng | Nhập hàng |
| Tiêu đề | Từ chối ghi chú vượt 500 ký tự ở máy chủ |
| Tiền điều kiện | Đăng nhập MANAGER trên môi trường riêng; bút bi tồn 13. Chuẩn bị chuỗi 501 chữ a. Chỉ trên trang thử, bỏ thuộc tính maxlength của ô Ghi chú bằng công cụ Inspect của trình duyệt. |
| Các bước test | 1. Chọn bút bi, nhập số lượng 2 và dán chuỗi 501 ký tự vào Ghi chú.<br>2. Bấm Ghi nhận nhập kho; kiểm tra thông báo, tồn và lịch sử.<br>3. Tải lại trang để khôi phục giới hạn nhập của ô Ghi chú. |
| Dữ liệu test | Số lượng 2; ghi chú gồm 501 chữ a; tồn trước 13. |
| Kết quả mong đợi | Ứng dụng báo “Ghi chú không được vượt quá 500 ký tự.”; tồn vẫn 13 và không lưu lượt nhập. |
| Kết quả thực tế | Nhập 501 ký tự được gửi tới ứng dụng và hiện “Ghi chú không được vượt quá 500 ký tự.”; tồn bút bi vẫn 13, không thêm lịch sử. |
| Trạng thái | Đạt |
| Ghi chú | Kiểm tra giới hạn 500 ký tự tại máy chủ.<br>Ảnh: [TC-TR-03-ghi-chu-501.png](minh-chung/kiem-thu-thu-cong/TC-TR-03-ghi-chu-501.png) |

### TC-TR-04. Sửa dữ liệu sai rồi nhập thành công

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-06 |
| Test case ID | TC-TR-04 |
| Chức năng | Nhập hàng |
| Tiêu đề | Sửa dữ liệu sai rồi nhập thành công |
| Tiền điều kiện | Đăng nhập MANAGER; bút bi tồn 13. |
| Các bước test | 1. Chọn bút bi; nhập số lượng 0 rồi bấm Ghi nhận nhập kho.<br>2. Sau khi thấy lỗi, sửa số lượng thành 2 và ghi chú “Sửa lượng nhập sau lỗi”.<br>3. Bấm Ghi nhận nhập kho; kiểm tra tồn và lượt nhập gần nhất. |
| Dữ liệu test | Lần đầu 0; lần sau 2; cùng sản phẩm, tồn trước 13. |
| Kết quả mong đợi | Lần đầu có lỗi và không đổi tồn. Lần sau thành công, tồn 13 → 15; chỉ có một lượt nhập +2. |
| Kết quả thực tế | Gửi 0 bị từ chối; sửa thành 2 thì tồn 13→15 và thêm đúng một lịch sử “Sửa lượng nhập sau lỗi”. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-04a-truoc-khi-sua.png](minh-chung/kiem-thu-thu-cong/TC-TR-04a-truoc-khi-sua.png); [TC-TR-04b-sua-thanh-cong.png](minh-chung/kiem-thu-thu-cong/TC-TR-04b-sua-thanh-cong.png) |

### TC-TR-05. Nhân viên xem được kho và lịch sử

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-02, FR-05, FR-06 |
| Test case ID | TC-TR-05 |
| Chức năng | Xem kho |
| Tiêu đề | Nhân viên xem được kho và lịch sử |
| Tiền điều kiện | Đăng nhập STAFF ở phiên riêng; đã có lịch sử nhập. MANAGER có thể mở cùng kho để đối chiếu. |
| Các bước test | 1. Bấm Kho hàng; quan sát số lượng tồn và các khu vực trên trang.<br>2. Bấm Lịch sử nhập hàng; kiểm tra các lượt nhập.<br>3. Đối chiếu cùng sản phẩm với phiên MANAGER sau khi tải lại. |
| Dữ liệu test | STAFF demo_trang; bút bi tồn 19 tại thời điểm chụp, sau TC-TR-08 là 20. |
| Kết quả mong đợi | STAFF thấy cùng tồn và lịch sử với MANAGER, nhưng không có biểu mẫu Nhập hàng. |
| Kết quả thực tế | Demo_trang xem được kho và lịch sử, không có form nhập. Thấy bút bi 19 trước ca đồng bộ và 20 sau đó, khớp MANAGER. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-05-staff-xem-kho.png](minh-chung/kiem-thu-thu-cong/TC-TR-05-staff-xem-kho.png); [TC-TR-05b-staff-lich-su.png](minh-chung/kiem-thu-thu-cong/TC-TR-05b-staff-lich-su.png) |

### TC-TR-06. Lọc lịch sử theo sản phẩm

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-06 |
| Test case ID | TC-TR-06 |
| Chức năng | Lịch sử nhập |
| Tiêu đề | Lọc lịch sử theo sản phẩm |
| Tiền điều kiện | Đăng nhập MANAGER hoặc STAFF. Sau TC-TR-04, bút bi có ba lượt nhập; Giấy A4 chưa có lượt nhập. |
| Các bước test | 1. Mở Kho hàng → Lịch sử nhập hàng.<br>2. Tại Lọc theo sản phẩm, chọn bút bi và bấm Lọc lịch sử.<br>3. Chọn Giấy A4 Double A 70gsm, bấm Lọc lịch sử và kiểm tra kết quả. |
| Dữ liệu test | Bút bi Thiên Long TL-027; Giấy A4 Double A 70gsm. |
| Kết quả mong đợi | Lọc bút bi chỉ hiển thị lịch sử của bút bi. Lọc Giấy A4 hiển thị “Chưa có lần nhập hàng nào phù hợp.”; không thay đổi tồn. |
| Kết quả thực tế | Lọc bút bi chỉ hiện ba lịch sử chuẩn bị/nhập 3/nhập 2 tại thời điểm kiểm tra; lọc Giấy A4 trả “Chưa có lần nhập hàng nào phù hợp.”; thao tác xem không tăng tồn. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-06a-lich-su-but-bi.png](minh-chung/kiem-thu-thu-cong/TC-TR-06a-lich-su-but-bi.png); [TC-TR-06b-lich-su-trong.png](minh-chung/kiem-thu-thu-cong/TC-TR-06b-lich-su-trong.png) |

### TC-TR-07. Ghi nhận hai phiếu nhập độc lập

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-06 |
| Test case ID | TC-TR-07 |
| Chức năng | Nhập hàng |
| Tiêu đề | Ghi nhận hai phiếu nhập độc lập |
| Tiền điều kiện | Đăng nhập MANAGER; bút bi tồn 15. Mở trang Kho hàng ở hai tab để có hai biểu mẫu riêng. |
| Các bước test | 1. Ở tab A, chọn bút bi, nhập 2 rồi bấm Ghi nhận nhập kho.<br>2. Ở tab B, chọn cùng bút bi, nhập 2 rồi bấm Ghi nhận nhập kho.<br>3. Kiểm tra tồn và hai lượt nhập gần nhất. |
| Dữ liệu test | Hai phiếu khác nhau; mỗi phiếu nhập 2; tồn trước 15. |
| Kết quả mong đợi | Phiếu A tăng tồn 15 → 17; phiếu B tăng 17 → 19. Lưu hai lượt nhập +2, không bỏ sót phiếu. |
| Kết quả thực tế | Hai form mở riêng cùng nhập 2: phiếu A làm tồn 15→17, phiếu B 17→19; hai lịch sử độc lập. |
| Trạng thái | Đạt |
| Ghi chú | Hai phiếu khác nhau, gửi tuần tự.<br>Ảnh: [TC-TR-07a-phieu-A.png](minh-chung/kiem-thu-thu-cong/TC-TR-07a-phieu-A.png); [TC-TR-07b-phieu-B.png](minh-chung/kiem-thu-thu-cong/TC-TR-07b-phieu-B.png) |

### TC-TR-08. Nhập ở quản lý và xem lại bằng nhân viên

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-05, FR-06 |
| Test case ID | TC-TR-08 |
| Chức năng | Đồng bộ kho |
| Tiêu đề | Nhập ở quản lý và xem lại bằng nhân viên |
| Tiền điều kiện | MANAGER và STAFF đăng nhập ở hai phiên riêng, cùng ứng dụng và database. Bút bi tồn 19. |
| Các bước test | 1. MANAGER mở Kho hàng, nhập thêm 1 bút bi.<br>2. STAFF tải lại Kho hàng, tìm bút bi trong bảng tồn.<br>3. Mở Lịch sử nhập hàng để đối chiếu lượt nhập vừa tạo. |
| Dữ liệu test | MANAGER demo_manager; STAFF demo_trang; nhập 1; tồn trước 19. |
| Kết quả mong đợi | Cả hai role thấy tồn 20 và cùng lượt nhập 19 → 20; dữ liệu không bị tách theo tài khoản. |
| Kết quả thực tế | MANAGER tại 127.0.0.1 nhập 1, tồn bút bi 19→20; STAFF tại localhost tải lại thấy cùng tồn 20 và lịch sử 19→20. Hai hostname cùng server 8087, cookie đăng nhập tách nhau. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-08a-manager-nhap-1.png](minh-chung/kiem-thu-thu-cong/TC-TR-08a-manager-nhap-1.png); [TC-TR-08b-staff-ton-20.png](minh-chung/kiem-thu-thu-cong/TC-TR-08b-staff-ton-20.png) |

### TC-TR-09. Phân loại đúng ở ranh giới ngưỡng 10

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-03 |
| Test case ID | TC-TR-09 |
| Chức năng | Cảnh báo tồn |
| Tiêu đề | Phân loại đúng ở ranh giới ngưỡng 10 |
| Tiền điều kiện | Đăng nhập MANAGER; ba sản phẩm đang bán có tồn lần lượt 0, 9, 10; ngưỡng cảnh báo 10. |
| Các bước test | 1. Mở Kho hàng và kiểm tra tồn của ba sản phẩm.<br>2. Bấm Cảnh báo tồn kho; tìm Giấy A4, Vở Campus và Thước Deli.<br>3. Đối chiếu trạng thái và danh sách cảnh báo. |
| Dữ liệu test | Giấy A4: 0; Vở Campus: 9; Thước Deli: 10; ngưỡng: 10. |
| Kết quả mong đợi | Giấy A4 được báo Hết hàng; Vở Campus được báo Sắp hết hàng; Thước Deli tồn đúng 10 không nằm trong danh sách cảnh báo. |
| Kết quả thực tế | Ngưỡng 10: Giấy A4 tồn 0 được ghi Hết hàng; Vở Campus tồn 9 ghi Sắp hết hàng; Thước Deli tồn 10 không xuất hiện. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-09-ranh-gioi-0-9-10.png](minh-chung/kiem-thu-thu-cong/TC-TR-09-ranh-gioi-0-9-10.png); [TC-TR-01-ton-truoc.png](minh-chung/kiem-thu-thu-cong/TC-TR-01-ton-truoc.png) |

### TC-TR-10. Gỡ cảnh báo khi nhập đủ ngưỡng

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-03, FR-06 |
| Test case ID | TC-TR-10 |
| Chức năng | Cảnh báo tồn |
| Tiêu đề | Gỡ cảnh báo khi nhập đủ ngưỡng |
| Tiền điều kiện | Đăng nhập MANAGER; Vở Campus tồn 9 và đang được cảnh báo; ngưỡng 10. |
| Các bước test | 1. Mở Kho hàng, chọn Vở Campus và nhập thêm 1.<br>2. Mở Cảnh báo tồn kho và tải lại trang.<br>3. Kiểm tra danh sách cảnh báo và lượt nhập của vở. |
| Dữ liệu test | Vở Campus 200 trang; số lượng 1; tồn trước 9. |
| Kết quả mong đợi | Vở có tồn 10, lịch sử ghi 9 → 10; vở không còn trong danh sách cảnh báo sắp hết. |
| Kết quả thực tế | Nhập 1 vở làm tồn 9→10, có lịch sử; tải lại cảnh báo không còn Vở Campus, số mặt hàng sắp hết từ 1 về 0. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-10a-nhap-9-len-10.png](minh-chung/kiem-thu-thu-cong/TC-TR-10a-nhap-9-len-10.png); [TC-TR-10b-het-canh-bao.png](minh-chung/kiem-thu-thu-cong/TC-TR-10b-het-canh-bao.png) |

### TC-TR-11. Không cảnh báo nhập hàng đã ngừng bán

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-03 |
| Test case ID | TC-TR-11 |
| Chức năng | Cảnh báo tồn |
| Tiêu đề | Không cảnh báo nhập hàng đã ngừng bán |
| Tiền điều kiện | Đăng nhập MANAGER; Bút chì Staedtler 2B đã ngừng bán, tồn 3; ngưỡng 10. |
| Các bước test | 1. Mở Sản phẩm, kiểm tra bút chì có trạng thái Ngừng bán.<br>2. Mở Kho hàng → Cảnh báo tồn kho.<br>3. Tìm bút chì trong danh sách cần nhập. |
| Dữ liệu test | Bút chì Staedtler 2B; trạng thái Ngừng bán; tồn 3. |
| Kết quả mong đợi | Bút chì không xuất hiện trong danh sách cần nhập dù tồn nhỏ hơn 10; trạng thái và tồn của sản phẩm giữ nguyên. |
| Kết quả thực tế | Bút chì Staedtler tồn 3 có trạng thái Ngừng bán trên danh mục nhưng không có trong danh sách cảnh báo. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-11-loai-hang-ngung-ban.png](minh-chung/kiem-thu-thu-cong/TC-TR-11-loai-hang-ngung-ban.png); [TC-TR-11b-san-pham-ngung-ban.png](minh-chung/kiem-thu-thu-cong/TC-TR-11b-san-pham-ngung-ban.png) |

### TC-TR-12. Thống kê đúng doanh thu theo ngày

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-02 |
| Test case ID | TC-TR-12 |
| Chức năng | Doanh thu |
| Tiêu đề | Thống kê đúng doanh thu theo ngày |
| Tiền điều kiện | Đăng nhập MANAGER; thực hiện trước TC-TR-19. Có hai đơn hoàn tất lập ngày 28/12/2026, tổng 15.000 đồng. |
| Các bước test | 1. Bấm Doanh thu → Theo ngày.<br>2. Chọn Tháng thống kê là 12/2026, bấm Xem thống kê.<br>3. Đối chiếu ngày 28, các ngày còn lại và dòng Tổng cộng với hai đơn đã chuẩn bị. |
| Dữ liệu test | Tháng 12/2026; đơn 5364305b…: 10.000 đồng; đơn 46a0b47f…: 5.000 đồng. |
| Kết quả mong đợi | Ngày 28 có 2 đơn, doanh thu 15.000 đồng; các ngày khác bằng 0. Tổng cộng bằng 15.000 đồng, mỗi đơn chỉ được tính một lần. |
| Kết quả thực tế | Kỳ 12/2026 trước ca bán TC-TR-19 có hai đơn hoàn tất: 5364305b… =10.000đ, 46a0b47f… =5.000đ, cùng ngày lập 28/12/2026. Bảng có ngày 28 là 2 đơn/15.000đ, các ngày khác 0, tổng kỳ 15.000đ. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-12-doanh-thu-theo-ngay.png](minh-chung/kiem-thu-thu-cong/TC-TR-12-doanh-thu-theo-ngay.png) |

### TC-TR-13. Thống kê đúng doanh thu theo tháng

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-02 |
| Test case ID | TC-TR-13 |
| Chức năng | Doanh thu |
| Tiêu đề | Thống kê đúng doanh thu theo tháng |
| Tiền điều kiện | Đăng nhập MANAGER; cùng dữ liệu với TC-TR-12 và thực hiện trước TC-TR-19. |
| Các bước test | 1. Bấm Doanh thu → Theo tháng.<br>2. Nhập Năm thống kê là 2026, bấm Xem thống kê.<br>3. Kiểm tra đủ 12 tháng, tháng 12 và tổng cả năm. |
| Dữ liệu test | Năm 2026; hai đơn hoàn tất trong tháng 12, tổng 15.000 đồng. |
| Kết quả mong đợi | Bảng đủ 12 tháng; tháng 12 có 2 đơn, 15.000 đồng; 11 tháng còn lại bằng 0. Tổng năm bằng 15.000 đồng. |
| Kết quả thực tế | Năm 2026 có đủ 12 tháng; tháng 12 là 2 đơn/15.000đ, 11 tháng còn lại 0; tổng năm 15.000đ ở thời điểm trước TC-TR-19. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-13-doanh-thu-theo-thang.png](minh-chung/kiem-thu-thu-cong/TC-TR-13-doanh-thu-theo-thang.png) |

### TC-TR-14. Hiển thị kỳ không có đơn hoàn tất

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-02 |
| Test case ID | TC-TR-14 |
| Chức năng | Doanh thu |
| Tiêu đề | Hiển thị kỳ không có đơn hoàn tất |
| Tiền điều kiện | Đăng nhập MANAGER; xác nhận năm 2025 không có đơn hoàn tất trong database riêng. |
| Các bước test | 1. Mở Doanh thu → Theo tháng.<br>2. Nhập năm 2025 rồi bấm Xem thống kê.<br>3. Quan sát thông báo, các tháng và dòng tổng. |
| Dữ liệu test | Năm thống kê: 2025. |
| Kết quả mong đợi | Hiển thị “Không có đơn hoàn tất trong kỳ đã chọn.”; vẫn có đủ 12 tháng, mỗi tháng 0 đơn và 0 đồng; tổng kỳ bằng 0. |
| Kết quả thực tế | Năm 2025 có đủ 12 tháng, tất cả 0 đơn/0đ, hiện thông báo không có đơn hoàn tất trong kỳ. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-14-ky-trong.png](minh-chung/kiem-thu-thu-cong/TC-TR-14-ky-trong.png) |

### TC-TR-15. Từ chối năm ngoài phạm vi cho phép

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | EX-02 |
| Test case ID | TC-TR-15 |
| Chức năng | Doanh thu |
| Tiêu đề | Từ chối năm ngoài phạm vi cho phép |
| Tiền điều kiện | Đăng nhập MANAGER; mở Doanh thu → Theo tháng. |
| Các bước test | 1. Nhập năm 1999 và bấm Xem thống kê; đọc lỗi dưới trường Năm thống kê.<br>2. Thay bằng 2101 và bấm Xem thống kê lần nữa.<br>3. Kiểm tra cả hai lần đều có thông báo rõ ràng. |
| Dữ liệu test | Hai lần thử: 1999 và 2101; phạm vi hợp lệ 2000–2100. |
| Kết quả mong đợi | Cả hai lần đều báo “Vui lòng nhập năm từ 2000 đến 2100.”; không tạo hoặc sửa giao dịch. |
| Kết quả thực tế | Thử lần lượt 1999 và 2101; cả hai hiện “Vui lòng nhập năm từ 2000 đến 2100.” trên trang ứng dụng; không đổi dữ liệu. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-15a-nam-1999.png](minh-chung/kiem-thu-thu-cong/TC-TR-15a-nam-1999.png); [TC-TR-15b-nam-2101.png](minh-chung/kiem-thu-thu-cong/TC-TR-15b-nam-2101.png) |

### TC-TR-16. Chặn nhân viên xem báo cáo doanh thu

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-02, EX-02 |
| Test case ID | TC-TR-16 |
| Chức năng | Doanh thu |
| Tiêu đề | Chặn nhân viên xem báo cáo doanh thu |
| Tiền điều kiện | Có hai phiên đăng nhập riêng: STAFF và MANAGER. |
| Các bước test | 1. Ở phiên STAFF, nhập trực tiếp /reports/revenue vào thanh địa chỉ.<br>2. Quan sát trang phản hồi và kiểm tra có lộ số liệu doanh thu hay không.<br>3. Ở phiên MANAGER, mở cùng đường dẫn để đối chiếu. |
| Dữ liệu test | STAFF demo_trang; MANAGER demo_manager; đường dẫn /reports/revenue. |
| Kết quả mong đợi | STAFF nhận trang lỗi 403, không thấy báo cáo; MANAGER mở được báo cáo doanh thu. |
| Kết quả thực tế | Demo_trang nhập trực tiếp /reports/revenue, ứng dụng hiện Lỗi 403/không có quyền truy cập, không hiện doanh thu; MANAGER đã xem được cùng đường dẫn. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-16-staff-bi-tu-choi.png](minh-chung/kiem-thu-thu-cong/TC-TR-16-staff-bi-tu-choi.png); [TC-TR-12-doanh-thu-theo-ngay.png](minh-chung/kiem-thu-thu-cong/TC-TR-12-doanh-thu-theo-ngay.png) |

### TC-TR-17. Hiển thị số liệu toàn cửa hàng cho quản lý

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-05, EX-02, EX-03 |
| Test case ID | TC-TR-17 |
| Chức năng | Tổng quan |
| Tiêu đề | Hiển thị số liệu toàn cửa hàng cho quản lý |
| Tiền điều kiện | Đăng nhập MANAGER; đầu đợt có 2 đơn hôm nay tổng 15.000 đồng, 5 sản phẩm đang bán và 1 mặt hàng hết tồn. |
| Các bước test | 1. Mở Tổng quan, ghi số đơn hôm nay, tổng bán, số sản phẩm đang bán và hết tồn.<br>2. Sau khi hoàn thành TC-TR-19, tải lại Tổng quan.<br>3. Đối chiếu tổng bán với ba đơn và danh sách đơn gần đây. |
| Dữ liệu test | Trước TC-TR-19: 10.000 + 5.000 đồng; sau TC-TR-19 thêm đơn 7.000 đồng. |
| Kết quả mong đợi | Ban đầu hiện 2 đơn, 15.000 đồng; sau bán hiện 3 đơn, 22.000 đồng. Có 5 sản phẩm đang bán và 1 mặt hàng hết tồn. |
| Kết quả thực tế | Ban đầu MANAGER thấy 2 đơn/15.000đ, 5 sản phẩm đang bán, 1 mặt hàng hết tồn; sau TC-TR-19 thấy 3 đơn/22.000đ, khớp ba đơn 10.000+5.000+7.000đ. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-17-tong-quan-quan-ly.png](minh-chung/kiem-thu-thu-cong/TC-TR-17-tong-quan-quan-ly.png); [TC-TR-17b-tong-quan-sau-dien-tap.png](minh-chung/kiem-thu-thu-cong/TC-TR-17b-tong-quan-sau-dien-tap.png) |

### TC-TR-18. Tách số liệu bán theo từng nhân viên

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-02, FR-05 |
| Test case ID | TC-TR-18 |
| Chức năng | Tổng quan |
| Tiêu đề | Tách số liệu bán theo từng nhân viên |
| Tiền điều kiện | Hai STAFF đăng nhập riêng. Ban đầu demo_trang có đơn 10.000 đồng, demo_staff có đơn 5.000 đồng, đều lập trong ngày kiểm tra. |
| Các bước test | 1. Ở phiên demo_trang, mở Tổng quan và ghi số đơn, tổng bán.<br>2. Ở phiên demo_staff, mở Tổng quan và đối chiếu đơn của tài khoản này.<br>3. Sau TC-TR-19, tải lại phiên demo_trang; so số liệu bán và các chỉ số sản phẩm, tồn dùng chung. |
| Dữ liệu test | demo_trang: 10.000 đồng, sau TC-TR-19 thêm 7.000 đồng; demo_staff: 5.000 đồng. |
| Kết quả mong đợi | demo_trang thấy 1 đơn/10.000 đồng, sau bán là 2 đơn/17.000 đồng. demo_staff chỉ thấy 1 đơn/5.000 đồng; các chỉ số sản phẩm, hết tồn giống nhau. |
| Kết quả thực tế | Demo_trang ban đầu chỉ thấy 1 đơn/10.000đ; sau bán có 2 đơn/17.000đ. demo_staff chỉ thấy đơn 46a0b47f…/5.000đ, không có đơn của demo_trang. Cùng thấy 5 sản phẩm đang bán và 1 hết tồn. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-18a-tong-quan-trang.png](minh-chung/kiem-thu-thu-cong/TC-TR-18a-tong-quan-trang.png); [TC-TR-18b-tong-quan-staff-khac.png](minh-chung/kiem-thu-thu-cong/TC-TR-18b-tong-quan-staff-khac.png); [TC-TR-20b-khong-them-don.png](minh-chung/kiem-thu-thu-cong/TC-TR-20b-khong-them-don.png) |

### TC-TR-19. Bán một sản phẩm và đối chiếu tồn, cảnh báo

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-05, FR-09, FR-11, EX-03 |
| Test case ID | TC-TR-19 |
| Chức năng | Đối chiếu tồn sau bán |
| Tiêu đề | Bán một sản phẩm và đối chiếu tồn, cảnh báo |
| Tiền điều kiện | STAFF và MANAGER đăng nhập riêng; Thước Deli đang bán, tồn 10, giá 7.000 đồng; giỏ STAFF rỗng. |
| Các bước test | 1. STAFF mở Bán hàng, thêm 1 Thước Deli vào giỏ.<br>2. Chọn thanh toán tiền mặt mô phỏng và xác nhận bán; ghi mã đơn hoàn tất.<br>3. MANAGER tải lại Kho hàng và mở Cảnh báo tồn kho để đối chiếu. |
| Dữ liệu test | Thước kẻ Deli 20cm; mua 1; tồn trước 10; giá 7.000 đồng. |
| Kết quả mong đợi | Có đơn hoàn tất tổng 7.000 đồng. Kho giảm đúng một lần từ 10 xuống 9; thước xuất hiện trong cảnh báo sắp hết. |
| Kết quả thực tế | STAFF bán 1 Thước Deli giá 7.000đ bằng thanh toán tiền mặt mô phỏng, đơn ba906c21-e2fe-4c53-8e14-c796127b97cd Hoàn tất; MANAGER thấy tồn 10→9 và cảnh báo sắp hết. |
| Trạng thái | Đạt |
| Ghi chú | Ảnh: [TC-TR-19a-truoc-ban.png](minh-chung/kiem-thu-thu-cong/TC-TR-19a-truoc-ban.png); [TC-TR-19b-don-hoan-tat.png](minh-chung/kiem-thu-thu-cong/TC-TR-19b-don-hoan-tat.png); [TC-TR-19c-ton-9-sau-ban.png](minh-chung/kiem-thu-thu-cong/TC-TR-19c-ton-9-sau-ban.png) |

### TC-TR-20. Từ chối thêm số lượng vượt tồn

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | FR-05, FR-09, FR-11 |
| Test case ID | TC-TR-20 |
| Chức năng | Đối chiếu tồn sau bán |
| Tiêu đề | Từ chối thêm số lượng vượt tồn |
| Tiền điều kiện | Sau TC-TR-19, Thước Deli tồn 9; giỏ STAFF rỗng. STAFF có 2 đơn/17.000 đồng, cửa hàng có 3 đơn/22.000 đồng. |
| Các bước test | 1. STAFF mở Bán hàng, chọn Thước Deli và nhập số lượng 10.<br>2. Bấm thêm vào giỏ; đọc thông báo và kiểm tra giỏ.<br>3. Đối chiếu tồn và số đơn với dữ liệu trước khi thử. |
| Dữ liệu test | Yêu cầu 10 Thước Deli khi chỉ còn 9. |
| Kết quả mong đợi | Bị từ chối ngay ở bước thêm giỏ, thông báo yêu cầu 10 nhưng chỉ còn 9. Giỏ rỗng; tồn vẫn 9, không có đơn hoàn tất mới. |
| Kết quả thực tế | Thử thêm 10 Thước Deli khi tồn 9; bị chặn ngay bước thêm giỏ với thông báo “Không đủ tồn kho: tổng yêu cầu 10 nhưng chỉ còn 9.” Giỏ rỗng, tồn 9; số đơn STAFF vẫn 2/17.000đ, toàn cửa hàng vẫn 3/22.000đ. |
| Trạng thái | Đạt |
| Ghi chú | Bị chặn ở bước thêm giỏ.<br>Ảnh: [TC-TR-20-tu-choi-vuot-ton.png](minh-chung/kiem-thu-thu-cong/TC-TR-20-tu-choi-vuot-ton.png); [TC-TR-20b-khong-them-don.png](minh-chung/kiem-thu-thu-cong/TC-TR-20b-khong-them-don.png) |

### TC-TR-21. Đăng nhập lại sau khi phiên ở trang kho hết hiệu lực

| Trường | Nội dung |
|---|---|
| Mã yêu cầu | NFR-01, NFR-03 |
| Test case ID | TC-TR-21 |
| Chức năng | Làm mới kho |
| Tiêu đề | Đăng nhập lại sau khi phiên ở trang kho hết hiệu lực |
| Tiền điều kiện | MANAGER đã đăng nhập, mở Kho hàng ở tab A và Tổng quan ở tab B trong cùng phiên. |
| Các bước test | 1. Ở tab B, bấm Đăng xuất.<br>2. Quay lại tab A, bấm Làm mới tồn kho; đăng nhập lại khi được chuyển đến Đăng nhập.<br>3. Kiểm tra trang sau đăng nhập; mở Kho hàng và bấm Làm mới tồn kho. |
| Dữ liệu test | Cùng phiên trình duyệt; yêu cầu tự cập nhật /inventory/status. |
| Kết quả mong đợi | Được chuyển đến trang đầy đủ sau đăng nhập, không hiển thị riêng mảnh bảng tồn. Trang kho vẫn làm mới được. |
| Kết quả thực tế | Đã thử trên trình duyệt: đăng nhập lại mở Tổng quan đầy đủ; quay lại kho và làm mới thành công. |
| Trạng thái | Đạt |
| Ghi chú | Ca hồi quy ngày 28/12/2026.<br>Ảnh: [TC-TR-21-MC-01-phien-het-hieu-luc.png](minh-chung/dang-nhap-lai/TC-TR-21-MC-01-phien-het-hieu-luc.png); [TC-TR-21-MC-02-dang-nhap-ve-tong-quan.png](minh-chung/dang-nhap-lai/TC-TR-21-MC-02-dang-nhap-ve-tong-quan.png); [TC-TR-21-MC-03-lam-moi-kho.png](minh-chung/dang-nhap-lai/TC-TR-21-MC-03-lam-moi-kho.png) |
