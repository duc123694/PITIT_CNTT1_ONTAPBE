# Bài làm CinemaBox – Database + Backend

Họ tên:
Mã sinh viên:
Lớp:

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/showtimes/{id}
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Em kết hợp 3 cơ chế nhiều tầng để chống bán vượt số ghế và bảo vệ dữ liệu:
1. **Tuần tự hoá theo từng suất chiếu ở tầng ứng dụng**: Sử dụng cơ chế đồng bộ hoá `synchronized` trên khoá ánh xạ theo ID của suất chiếu (`ConcurrentHashMap<Long, Object>`). Nhờ đó, các request đặt vé cho cùng một suất chiếu được xử lý tuần tự mà không làm nghẽn các suất chiếu độc lập khác.
2. **Khóa dòng dữ liệu ở tầng Persistence**: Sử dụng Pessimistic Locking (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) để sinh lệnh `SELECT ... FOR UPDATE` khi đọc thông tin suất chiếu bên trong `@Transactional(isolation = Isolation.READ_COMMITTED)`, đảm bảo không có giao dịch nào đọc dữ liệu suất chiếu khi giao dịch khác đang sửa.
3. **Ràng buộc toàn vẹn ở tầng Database**: Bổ sung ràng buộc `CONSTRAINT ck_showtimes_available_seats CHECK (available_seats >= 0)` trong `schema.sql` để chặn tuyệt đối trường hợp số ghế bị âm ở tầng vật lý.

Giải pháp đã được kiểm chứng bằng kiểm thử đa luồng `testConcurrentBookingsWithPaymentFailures` với 15 luồng đồng thời; kết quả toàn bộ dữ liệu ghế và vé khớp chính xác, số ghế còn lại không bao giờ âm.

### Cách bạn hoàn tác khi thanh toán lỗi

- Toàn bộ thao tác kiểm tra số ghế, trừ ghế và tạo vé được đưa vào một phương thức giao dịch `@Transactional(rollbackFor = Exception.class)` trong lớp `BookingTxService`.
- Việc gọi cổng thanh toán `PaymentGateway.charge(customerId, totalAmount)` được thực hiện sau khi cập nhật tạm thời số ghế của suất chiếu trong cùng transaction.
- Khi cổng thanh toán từ chối (ném ra `PaymentFailedException`), Spring Transaction Manager phát hiện `RuntimeException` và tự động đánh dấu rollback toàn bộ giao dịch.
- Nhờ đó, thay đổi trừ ghế được H2 Database rollback trở lại nguyên trạng ban đầu, và không có vé `CONFIRMED` nào được chèn vào bảng `bookings`.
- `GlobalExceptionHandler` bắt ngoại lệ `PaymentFailedException` và trả về mã lỗi HTTP 402 với mã lỗi `PAYMENT_FAILED` theo đúng quy định. Thao tác này đã được kiểm chứng thành công bằng unit test `testCreateBooking_PaymentFailed_Rollback`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

Tên lớp test: `vn.rikkei.cinemabox.CinemaBoxTest` (gồm 16 phương thức test, tổng cộng 20 test cases):

1. `testGetShowtime_Success`: Kiểm tra `GET /api/showtimes/{id}` trả về 200 OK với đầy đủ 6 trường dữ liệu (`id`, `movieTitle`, `roomName`, `startTime`, `price`, `availableSeats`), định dạng thời gian ISO-8601.
2. `testGetShowtime_NotFound`: Kiểm tra `GET /api/showtimes/{id}` với ID không tồn tại trả về 404 NOT_FOUND theo cấu trúc `ApiError`.
3. `testCreateCustomer_Success`: Kiểm tra `POST /api/customers` tạo khách hợp lệ trả về 201 CREATED, mặc định hạng `STANDARD`, và đọc lại được bằng GET.
4. `testGetCustomer_NotFound`: Kiểm tra `GET /api/customers/{id}` với khách không tồn tại trả về 404 NOT_FOUND.
5. `testCreateCustomer_ValidationFailed`: Kiểm tra `POST /api/customers` với body sai quy tắc (tên rỗng, email sai cú pháp, số điện thoại không hợp lệ, hạng thành viên lạ) trả về 400 `VALIDATION_FAILED` kèm mảng `details`.
6. `testCreateCustomer_DuplicateEmail`: Kiểm tra tạo khách hàng có email đã tồn tại trả về 409 `CONFLICT` và không tạo bản ghi mới.
7. `testCustomerPaginationAndBadParams`: Kiểm tra `GET /api/customers` phân trang: trang đầu, trang vượt quá (trả về danh sách rỗng 200 OK), các trường hợp lỗi như page âm, size ngoài 1..50, tham số dạng chữ hoặc body JSON hỏng đều trả về 400 `BAD_REQUEST`.
8. `testCreateBooking_Success_WithGoldDiscount`: Kiểm tra đặt vé thành công trả về 201 `CONFIRMED`, tự động giảm giá 10% cho khách hàng hạng `GOLD`, sinh mã `paymentRef` và trừ ghế chính xác.
9. `testCreateBooking_ValidationAndNotFound`: Kiểm tra đặt vé sai validation (quantity > 10) trả về 400 `VALIDATION_FAILED`; khách hàng hoặc suất chiếu không tồn tại trả về 404 `NOT_FOUND`.
10. `testCreateBooking_NotEnoughSeats`: Kiểm tra đặt vé khi số ghế yêu cầu vượt quá số ghế còn lại trả về 409 `NOT_ENOUGH_SEATS` và không làm đổi dữ liệu.
11. `testCreateBooking_PaymentFailed_Rollback`: Kiểm tra khi cổng thanh toán từ chối (số tiền > 1.000.000đ) trả về 402 `PAYMENT_FAILED`, cơ sở dữ liệu được hoàn tác (ghế giữ nguyên, không lưu vé CONFIRMED).
12. `testCancelBooking_SuccessAndInvalidState`: Kiểm tra nâng cao (4.3.4a) `POST /api/bookings/{id}/cancel` huỷ vé CONFIRMED thành công trả về 200 `CANCELLED` và hoàn lại ghế; huỷ vé đã CANCELLED trả về 409 `INVALID_STATE`; vé không tồn tại trả về 404 `NOT_FOUND`.
13. `testDatabaseConstraint_SeatsCannotBeNegative`: Kiểm tra nâng cao (4.3.4b) cơ sở dữ liệu tự chặn khi có câu lệnh cập nhật `available_seats < 0`.
14. `testConcurrentBookingsWithPaymentFailures`: Kiểm tra nâng cao (4.3.4c, 4.3.4d) mô phỏng 15 luồng đồng thời đặt vé xen kẽ request lỗi thanh toán; xác minh không bao giờ bán vượt, số ghế ban đầu = số ghế còn lại + tổng vé CONFIRMED mới, mã trả về chỉ gồm 201, 402 hoặc 409.
15. `testSql_I1`, `testSql_I2`, `testSql_I3`: Kiểm tra tính đúng đắn và thực thi của 3 câu lệnh SQL tầng Intern.
16. `testSql_F1`, `testSql_F2`, `testSql_F3`: Kiểm tra lệnh tạo bảng reviews (kèm ràng buộc) và 2 câu lệnh thống kê SQL tầng Fresher.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách xử lý đồng thời cho bài toán đặt vé xem phim khi cổng thanh toán có độ trễ 80ms và có thể thất bại | Gợi ý sử dụng Pessimistic Locking hoặc phân tách transaction, hoặc khóa cấp JVM kết hợp DB Lock | **Giữ và kết hợp**: Em giữ giải pháp khóa cấp JVM theo `showtimeId` kết hợp `@Lock(LockModeType.PESSIMISTIC_WRITE)` trong transaction. Lý do: vừa loại bỏ xung đột tranh chấp giữa các luồng cùng suất chiếu, vừa không làm nghẽn các suất chiếu khác. Đã kiểm chứng qua test đồng thời `testConcurrentBookingsWithPaymentFailures`. |
| 2 | Làm sao để tự động hoàn tác (rollback) số ghế khi cổng thanh toán ném ngoại lệ `PaymentFailedException` | Đặt `@Transactional(rollbackFor = Exception.class)` trên service thực thi đặt vé và gọi hàm `charge()` bên trong transaction | **Giữ**: Vì `PaymentFailedException` kế thừa từ `RuntimeException`, khi ném ra trong transaction thì Spring tự động rollback mọi thay đổi (kể cả thao tác trừ ghế). Em kiểm chứng qua test `testCreateBooking_PaymentFailed_Rollback` thấy số ghế giữ nguyên hoàn toàn. |
| 3 | Cách cấu hình để các trường ngày giờ như `startTime`, `createdAt` luôn tuần tự hoá theo chuẩn ISO `yyyy-MM-dd'T'HH:mm:ss` mà không mất giây | Đặt cấu hình `spring.jackson.serialization.write-dates-as-timestamps=false` và thêm `@JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")` trên các trường DTO | **Giữ**: Đảm bảo cả khi giây bằng `:00` thì Jackson vẫn in ra đầy đủ chuẩn `yyyy-MM-ddTHH:mm:ss` đúng theo ví dụ mẫu của đề bài. Đã kiểm chứng qua `testGetShowtime_Success`. |
