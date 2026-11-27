package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.CreateBookingRequest;
import vn.rikkei.cinemabox.customer.CreateCustomerRequest;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class CinemaBoxTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ==========================================
    // 4.1.4 Showtime API Tests (Intern)
    // ==========================================

    @Test
    @DisplayName("BE-I1 to BE-I4: GET /api/showtimes/{id} thành công với đủ 6 trường")
    void testGetShowtime_Success() throws Exception {
        mvc.perform(get("/api/showtimes/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.movieTitle").value("Biệt Đội Sấm Sét"))
                .andExpect(jsonPath("$.roomName").value("Phòng IMAX"))
                .andExpect(jsonPath("$.startTime").value("2026-12-04T19:00:00"))
                .andExpect(jsonPath("$.price").value(120000))
                .andExpect(jsonPath("$.availableSeats").value(35));
    }

    @Test
    @DisplayName("BE-I5: GET /api/showtimes/{id} không tồn tại trả về 404 NOT_FOUND")
    void testGetShowtime_NotFound() throws Exception {
        mvc.perform(get("/api/showtimes/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/showtimes/99999"));
    }

    // ==========================================
    // 4.2.4 Customer API Tests (Fresher)
    // ==========================================

    @Test
    @DisplayName("BE-F1: POST /api/customers tạo khách hợp lệ trả về 201, mặc định STANDARD")
    void testCreateCustomer_Success() throws Exception {
        CreateCustomerRequest req = new CreateCustomerRequest(
                "Trần Thị Thu",
                "thu.tran.test@example.com",
                "0912345678",
                null
        );

        MvcResult result = mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.fullName").value("Trần Thị Thu"))
                .andExpect(jsonPath("$.email").value("thu.tran.test@example.com"))
                .andExpect(jsonPath("$.phone").value("0912345678"))
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andReturn();

        // BE-F2: Đọc lại thông tin khách vừa tạo
        Number newId = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/customers/" + newId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(newId))
                .andExpect(jsonPath("$.email").value("thu.tran.test@example.com"));
    }

    @Test
    @DisplayName("BE-F2: GET /api/customers/{id} không tồn tại trả về 404")
    void testGetCustomer_NotFound() throws Exception {
        mvc.perform(get("/api/customers/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("BE-F5: POST /api/customers dữ liệu sai quy tắc trả về 400 VALIDATION_FAILED kèm details")
    void testCreateCustomer_ValidationFailed() throws Exception {
        CreateCustomerRequest req = new CreateCustomerRequest(
                "", // Blank fullName
                "invalid-email", // Bad email
                "123", // Phone not 10 digits starting with 0
                "PLATINUM" // Not STANDARD or GOLD
        );

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details", hasSize(greaterThanOrEqualTo(3))));
    }

    @Test
    @DisplayName("BE-F6: POST /api/customers trùng email trả về 409 CONFLICT")
    void testCreateCustomer_DuplicateEmail() throws Exception {
        CreateCustomerRequest req = new CreateCustomerRequest(
                "Nguyễn Văn An Duplicate",
                "an.nguyen@example.com", // Đã có trong data.sql
                "0901234567",
                "STANDARD"
        );

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    @DisplayName("BE-F3, BE-F4, BE-F7: Phân trang khách hàng và xử lý tham số sai")
    void testCustomerPaginationAndBadParams() throws Exception {
        // Trang đầu hợp lệ
        mvc.perform(get("/api/customers?page=0&size=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(8)))
                .andExpect(jsonPath("$.totalPages", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.content", hasSize(5)));

        // Trang vượt quá: content rỗng, 200 OK, totalElements vẫn đúng
        mvc.perform(get("/api/customers?page=999&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(999))
                .andExpect(jsonPath("$.content", empty()))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(8)));

        // Page âm -> 400 BAD_REQUEST
        mvc.perform(get("/api/customers?page=-1&size=10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Size ngoài khoảng 1..50 -> 400 BAD_REQUEST
        mvc.perform(get("/api/customers?page=0&size=100"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Tham số không phải số -> 400 BAD_REQUEST
        mvc.perform(get("/api/customers?page=abc&size=10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Body JSON hỏng -> 400 BAD_REQUEST
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid_json}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    // ==========================================
    // 4.3 Booking API Tests (Junior & Junior+)
    // ==========================================

    @Test
    @DisplayName("BE-J1, DB-J1: Đặt vé hợp lệ trả 201, giảm giá GOLD 10%, có paymentRef, trừ số ghế")
    void testCreateBooking_Success_WithGoldDiscount() throws Exception {
        // Customer 1 là GOLD (trong data.sql)
        // Showtime 6: price = 110000, available_seats = 20
        Showtime stBefore = showtimeRepository.findById(6L).orElseThrow();
        int seatsBefore = stBefore.getAvailableSeats();

        CreateBookingRequest req = new CreateBookingRequest(1L, 6L, 2);
        // 2 vé * 110,000 = 220,000 -> GOLD giảm 10% = 198,000 (dưới 1,000,000 nên thanh toán thành công)
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.customerId").value(1))
                .andExpect(jsonPath("$.showtimeId").value(6))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(198000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef", containsString("PAY-")))
                .andExpect(jsonPath("$.createdAt").exists());

        Showtime stAfter = showtimeRepository.findById(6L).orElseThrow();
        assertEquals(seatsBefore - 2, stAfter.getAvailableSeats());
    }

    @Test
    @DisplayName("BE-J2: Đặt vé thiếu trường hoặc quantity ngoài 1..10 trả về 400; không tìm thấy trả 404")
    void testCreateBooking_ValidationAndNotFound() throws Exception {
        // Quantity > 10
        CreateBookingRequest reqQuantityOver = new CreateBookingRequest(1L, 6L, 11);
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqQuantityOver)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        // Khách hàng không tồn tại
        CreateBookingRequest reqNoCustomer = new CreateBookingRequest(9999L, 6L, 2);
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqNoCustomer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // Suất chiếu không tồn tại
        CreateBookingRequest reqNoShowtime = new CreateBookingRequest(1L, 9999L, 2);
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqNoShowtime)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("BE-J3: Suất chiếu không đủ ghế trả về 409 NOT_ENOUGH_SEATS và không đổi dữ liệu")
    void testCreateBooking_NotEnoughSeats() throws Exception {
        // Showtime 7: available_seats = 8 (trong data.sql)
        Showtime stBefore = showtimeRepository.findById(7L).orElseThrow();
        int initialSeats = stBefore.getAvailableSeats();

        // Yêu cầu 9 vé (vượt quá 8 vé còn lại)
        CreateBookingRequest req = new CreateBookingRequest(2L, 7L, 9);
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        Showtime stAfter = showtimeRepository.findById(7L).orElseThrow();
        assertEquals(initialSeats, stAfter.getAvailableSeats());
    }

    @Test
    @DisplayName("BE-J4, DB-J2: Thanh toán bị từ chối trả về 402 PAYMENT_FAILED và hoàn tác toàn bộ dữ liệu")
    void testCreateBooking_PaymentFailed_Rollback() throws Exception {
        // Showtime 4: price = 120000, available_seats = 48
        // Customer 2: STANDARD
        // 10 vé * 120,000 = 1,200,000 > 1,000,000 hạn mức -> FakePaymentGateway từ chối
        Showtime stBefore = showtimeRepository.findById(4L).orElseThrow();
        int initialSeats = stBefore.getAvailableSeats();
        Integer confirmedCountBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = 4 AND status = 'CONFIRMED'", Integer.class);

        CreateBookingRequest req = new CreateBookingRequest(2L, 4L, 10);
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        // Kiểm tra ghế và booking: hoàn tác hoàn toàn
        Showtime stAfter = showtimeRepository.findById(4L).orElseThrow();
        assertEquals(initialSeats, stAfter.getAvailableSeats(), "Số ghế phải được giữ nguyên khi thanh toán thất bại");

        Integer confirmedCountAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = 4 AND status = 'CONFIRMED'", Integer.class);
        assertEquals(confirmedCountBefore, confirmedCountAfter, "Không được tạo vé CONFIRMED khi thanh toán thất bại");
    }

    // ==========================================
    // 4.3.4 Phần nâng cao (Junior+)
    // ==========================================

    @Test
    @DisplayName("BE-JA1, DB-JA3: POST /api/bookings/{id}/cancel huỷ vé CONFIRMED, hoàn lại ghế, trả về 200 CANCELLED")
    void testCancelBooking_SuccessAndInvalidState() throws Exception {
        // Tạo một vé mới thành công trước
        Showtime st = showtimeRepository.findById(5L).orElseThrow();
        int initialSeats = st.getAvailableSeats();

        CreateBookingRequest req = new CreateBookingRequest(2L, 5L, 2);
        MvcResult res = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();

        Number bookingId = com.jayway.jsonpath.JsonPath.read(res.getResponse().getContentAsString(), "$.id");

        // Huỷ vé lần 1: thành công
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bookingId))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.quantity").value(2));

        Showtime stRestored = showtimeRepository.findById(5L).orElseThrow();
        assertEquals(initialSeats, stRestored.getAvailableSeats(), "Số ghế phải được hoàn lại đầy đủ sau khi huỷ");

        // Huỷ vé lần 2: lỗi vì vé đã CANCELLED -> 409 INVALID_STATE
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        // Huỷ vé không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings/99999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("DB-JA1: Ràng buộc cơ sở dữ liệu chặn số ghế âm (CHECK available_seats >= 0)")
    void testDatabaseConstraint_SeatsCannotBeNegative() {
        boolean constraintEnforced = false;
        try {
            jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = 1");
        } catch (Exception e) {
            constraintEnforced = true;
        }
        assertTrue(constraintEnforced, "Cơ sở dữ liệu phải tự ném ngoại lệ khi cập nhật available_seats < 0");
    }

    @Test
    @DisplayName("BE-JA2, BE-JA3, DB-J3, DB-JA2: Kiểm tra đồng thời nhiều luồng đặt vé kèm thanh toán lỗi")
    void testConcurrentBookingsWithPaymentFailures() throws Exception {
        // Sử dụng Showtime 11: price = 130000, available_seats = 25
        Showtime st = showtimeRepository.findById(11L).orElseThrow();
        int initialSeats = st.getAvailableSeats();

        int numberOfThreads = 15;
        ExecutorService executor = Executors.newFixedThreadPool(numberOfThreads);
        CountDownLatch readyLatch = new CountDownLatch(numberOfThreads);
        CountDownLatch startLatch = new CountDownLatch(1);

        List<Future<Integer>> futures = new ArrayList<>();
        List<Integer> statusCodes = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < numberOfThreads; i++) {
            final int index = i;
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                readyLatch.await(5, TimeUnit.SECONDS);
                startLatch.await();

                // Xen kẽ các request:
                // Một số request đặt 8 vé giá 130,000 * 8 = 1,040,000 > 1,000,000 (thanh toán sẽ lỗi 402)
                // Các request khác đặt 2 vé giá 130,000 * 2 = 260,000 (thanh toán thành công nếu còn ghế)
                int quantity = (index % 4 == 0) ? 8 : 2;
                CreateBookingRequest req = new CreateBookingRequest(2L, 11L, quantity);

                MvcResult result = mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                        .andReturn();

                int statusCode = result.getResponse().getStatus();
                statusCodes.add(statusCode);
                return statusCode;
            }));
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown(); // Bắn đồng thời các luồng

        for (Future<Integer> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // Kiểm tra sau mọi tình huống:
        // 1. available_seats không bao giờ âm
        Showtime stFinal = showtimeRepository.findById(11L).orElseThrow();
        int remainingSeats = stFinal.getAvailableSeats();
        assertTrue(remainingSeats >= 0, "Số ghế còn lại không bao giờ được âm");

        // 2. Ghế ban đầu = Ghế còn lại + Tổng số vé CONFIRMED mới bán thêm
        Integer confirmedTicketsNew = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = 11 AND status = 'CONFIRMED' AND id > 15",
                Integer.class);
        assertEquals(initialSeats, remainingSeats + confirmedTicketsNew,
                "Ghế ban đầu phải bằng ghế còn lại cộng tổng số vé CONFIRMED");

        // 3. Không có vé CONFIRMED nào thiếu paymentRef
        Integer confirmedWithoutRef = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = 11 AND status = 'CONFIRMED' AND (payment_ref IS NULL OR payment_ref = '')",
                Integer.class);
        assertEquals(0, confirmedWithoutRef, "Mọi vé CONFIRMED đều phải có payment_ref");

        // 4. Các mã trả về chỉ có thể là 201 (thành công), 402 (thanh toán lỗi), hoặc 409 (hết ghế)
        for (int code : statusCodes) {
            assertTrue(code == 201 || code == 402 || code == 409,
                    "Mã trạng thái trả về (" + code + ") phải là 201, 402 hoặc 409");
        }
    }

    // ==========================================
    // SQL Files Verification (I1-I3, F1-F3)
    // ==========================================

    @Test
    @DisplayName("DB-I1: sql/intern/i1_phim_hanh_dong.sql chạy đúng")
    void testSql_I1() throws Exception {
        String sql = Files.readString(Path.of("sql/intern/i1_phim_hanh_dong.sql")).trim();
        List<String> titles = jdbcTemplate.query(sql, (rs, rowNum) -> rs.getString("title"));
        assertNotNull(titles);
        assertTrue(!titles.isEmpty());
    }

    @Test
    @DisplayName("DB-I2: sql/intern/i2_suat_chieu_05_12.sql chạy đúng")
    void testSql_I2() throws Exception {
        String sql = Files.readString(Path.of("sql/intern/i2_suat_chieu_05_12.sql")).trim();
        List<String> results = jdbcTemplate.query(sql, (rs, rowNum) -> rs.getString("title") + " - " + rs.getString("room_name"));
        assertNotNull(results);
    }

    @Test
    @DisplayName("DB-I3: sql/intern/i3_ve_cua_khach.sql chạy đúng")
    void testSql_I3() throws Exception {
        String sql = Files.readString(Path.of("sql/intern/i3_ve_cua_khach.sql")).trim();
        List<Long> bookingIds = jdbcTemplate.query(sql, (rs, rowNum) -> rs.getLong("booking_id"));
        assertNotNull(bookingIds);
    }

    @Test
    @DisplayName("DB-F1: sql/fresher/f1_reviews.sql tạo bảng và kiểm tra các ràng buộc")
    void testSql_F1() throws Exception {
        String sql = Files.readString(Path.of("sql/fresher/f1_reviews.sql")).trim();
        jdbcTemplate.execute(sql);

        // Chèn hợp lệ
        jdbcTemplate.update("INSERT INTO reviews (customer_id, movie_id, rating, content) VALUES (1, 1, 5, 'Phim rất hay')");

        // Rating > 5 -> phải bị chặn (DB-F1c)
        boolean ratingCheckFailed = false;
        try {
            jdbcTemplate.update("INSERT INTO reviews (customer_id, movie_id, rating) VALUES (2, 1, 6)");
        } catch (Exception e) {
            ratingCheckFailed = true;
        }
        assertTrue(ratingCheckFailed, "Rating ngoài 1..5 phải bị chặn");

        // Unique khách hàng + phim -> phải bị chặn (DB-F1d)
        boolean duplicateFailed = false;
        try {
            jdbcTemplate.update("INSERT INTO reviews (customer_id, movie_id, rating) VALUES (1, 1, 4)");
        } catch (Exception e) {
            duplicateFailed = true;
        }
        assertTrue(duplicateFailed, "Mỗi khách chỉ được đánh giá mỗi phim 1 lần");
    }

    @Test
    @DisplayName("DB-F2: sql/fresher/f2_doanh_thu_theo_phim.sql chạy đúng")
    void testSql_F2() throws Exception {
        String sql = Files.readString(Path.of("sql/fresher/f2_doanh_thu_theo_phim.sql")).trim();
        List<String> list = jdbcTemplate.query(sql, (rs, rowNum) -> rs.getString("title") + ": " + rs.getLong("so_ve") + " vé, " + rs.getLong("doanh_thu") + " đ");
        assertNotNull(list);
        assertEquals(10, list.size(), "Phải liệt kê đủ 10 phim kể cả chưa bán được vé");
    }

    @Test
    @DisplayName("DB-F3: sql/fresher/f3_khach_chi_tieu_cao.sql chạy đúng")
    void testSql_F3() throws Exception {
        String sql = Files.readString(Path.of("sql/fresher/f3_khach_chi_tieu_cao.sql")).trim();
        List<String> list = jdbcTemplate.query(sql, (rs, rowNum) -> rs.getString("full_name") + " (" + rs.getLong("tong_chi_tieu") + ")");
        assertNotNull(list);
        assertTrue(!list.isEmpty());
    }
}
