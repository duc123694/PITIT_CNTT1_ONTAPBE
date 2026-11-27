package vn.rikkei.cinemabox.booking;

import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.NotEnoughSeatsException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
public class BookingTxService {

    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final BookingRepository bookingRepository;
    private final PaymentGateway paymentGateway;

    public BookingTxService(CustomerRepository customerRepository,
                            ShowtimeRepository showtimeRepository,
                            BookingRepository bookingRepository,
                            PaymentGateway paymentGateway) {
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.bookingRepository = bookingRepository;
        this.paymentGateway = paymentGateway;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public BookingResponse bookInTransaction(CreateBookingRequest req) {
        Customer customer = customerRepository.findById(req.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + req.customerId()));

        Showtime showtime = showtimeRepository.findByIdForUpdate(req.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + req.showtimeId()));

        if (showtime.getAvailableSeats() < req.quantity()) {
            throw new NotEnoughSeatsException("Suất chiếu id=" + req.showtimeId()
                    + " không còn đủ ghế. Còn lại: " + showtime.getAvailableSeats()
                    + ", yêu cầu: " + req.quantity());
        }

        long originalAmount = showtime.getPrice() * req.quantity();
        long totalAmount = originalAmount;
        if ("GOLD".equalsIgnoreCase(customer.getMemberLevel())) {
            totalAmount = (originalAmount * 90) / 100;
        }

        showtime.setAvailableSeats(showtime.getAvailableSeats() - req.quantity());
        showtimeRepository.save(showtime);

        // Gọi cổng thanh toán (sẽ mất ~80ms và có thể ném PaymentFailedException)
        String paymentRef = paymentGateway.charge(customer.getId(), totalAmount);

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(req.quantity());
        booking.setTotalAmount(totalAmount);
        booking.setStatus("CONFIRMED");
        booking.setPaymentRef(paymentRef);
        booking.setCreatedAt(LocalDateTime.now());

        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public BookingResponse cancelInTransaction(Long id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));

        if (!"CONFIRMED".equals(booking.getStatus())) {
            throw new InvalidStateException("Vé không ở trạng thái CONFIRMED (trạng thái hiện tại: "
                    + booking.getStatus() + ")");
        }

        Showtime showtime = showtimeRepository.findByIdForUpdate(booking.getShowtime().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + booking.getShowtime().getId()));

        showtime.setAvailableSeats(showtime.getAvailableSeats() + booking.getQuantity());
        showtimeRepository.save(showtime);

        booking.setStatus("CANCELLED");
        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }
}
