package vn.rikkei.cinemabox.booking;

import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final BookingTxService bookingTxService;
    private final ConcurrentHashMap<Long, Object> locks = new ConcurrentHashMap<>();

    public BookingService(BookingRepository bookingRepository,
                          BookingTxService bookingTxService) {
        this.bookingRepository = bookingRepository;
        this.bookingTxService = bookingTxService;
    }

    private Object getLock(Long showtimeId) {
        return locks.computeIfAbsent(showtimeId, k -> new Object());
    }

    public BookingResponse createBooking(CreateBookingRequest req) {
        synchronized (getLock(req.showtimeId())) {
            return bookingTxService.bookInTransaction(req);
        }
    }

    public BookingResponse cancelBooking(Long id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));

        if (!"CONFIRMED".equals(booking.getStatus())) {
            throw new InvalidStateException("Vé không ở trạng thái CONFIRMED (trạng thái hiện tại: "
                    + booking.getStatus() + ")");
        }

        synchronized (getLock(booking.getShowtime().getId())) {
            return bookingTxService.cancelInTransaction(id);
        }
    }
}
