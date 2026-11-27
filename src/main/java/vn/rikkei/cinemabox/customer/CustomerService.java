package vn.rikkei.cinemabox.customer;

import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.DuplicateException;
import vn.rikkei.cinemabox.common.PageResponse;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;

@Service
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public CustomerResponse getById(Long id) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + id));
        return CustomerResponse.from(customer);
    }

    public PageResponse<CustomerResponse> list(int page, int size) {
        Page<Customer> customerPage = customerRepository.findAll(
                PageRequest.of(page, size, Sort.by("id").ascending())
        );
        Page<CustomerResponse> dtoPage = customerPage.map(CustomerResponse::from);
        return PageResponse.from(dtoPage);
    }

    @Transactional
    public CustomerResponse create(CreateCustomerRequest req) {
        String email = req.email().trim();
        if (customerRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateException("Email đã tồn tại trong hệ thống: " + email);
        }

        Customer customer = new Customer();
        customer.setFullName(req.fullName().trim());
        customer.setEmail(email);
        customer.setPhone(req.phone() != null ? req.phone().trim() : null);
        customer.setMemberLevel(req.memberLevel() != null && !req.memberLevel().isBlank()
                ? req.memberLevel().trim()
                : "STANDARD");
        customer.setCreatedAt(LocalDateTime.now());

        Customer saved = customerRepository.save(customer);
        return CustomerResponse.from(saved);
    }
}
