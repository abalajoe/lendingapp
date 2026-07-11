package com.tezza.lending.customer.service;

import com.tezza.lending.common.exception.BusinessException;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.customer.LoanLimit;
import com.tezza.lending.customer.dto.CustomerDTO.*;
import com.tezza.lending.customer.exception.CustomerNotFoundException;
import com.tezza.lending.customer.exception.LoanLimitNotFoundException;
import com.tezza.lending.customer.repository.CustomerRepository;
import com.tezza.lending.customer.repository.LoanLimitRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final LoanLimitRepository loanLimitRepository;

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        if (customerRepository.existsByEmail(request.email())) {
            throw new BusinessException("Customer with email " + request.email() + " already exists");
        }

        Customer customer = Customer.builder()
                .fullName(request.fullName())
                .email(request.email())
                .phone(request.phone())
                .build();
        customer = customerRepository.save(customer);

        LoanLimit loanLimit = LoanLimit.builder()
                .customer(customer)
                .maxAmount(request.initialLoanLimit())
                .availableAmount(request.initialLoanLimit())
                .build();
        loanLimitRepository.save(loanLimit);

        log.info("Created customer {} with loan limit {}", customer.getId(), request.initialLoanLimit());
        return toResponse(customer);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(UUID id) {
        return toResponse(findCustomerById(id));
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> getAllCustomers() {
        return customerRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public LoanLimitResponse getLoanLimit(UUID customerId) {
        findCustomerById(customerId);
        LoanLimit limit = loanLimitRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new LoanLimitNotFoundException(customerId));
        return toLoanLimitResponse(limit);
    }

    @Transactional
    public LoanLimitResponse updateLoanLimit(UUID customerId, UpdateLoanLimitRequest request) {
        findCustomerById(customerId);
        LoanLimit limit = loanLimitRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new LoanLimitNotFoundException(customerId));

        BigDecimal difference = request.newMaxAmount().subtract(limit.getMaxAmount());
        limit.setMaxAmount(request.newMaxAmount());
        limit.setAvailableAmount(limit.getAvailableAmount().add(difference));

        if (limit.getAvailableAmount().compareTo(java.math.BigDecimal.ZERO) < 0) {
            throw new BusinessException("New limit is lower than currently utilised amount");
        }

        limit = loanLimitRepository.save(limit);
        log.info("Updated loan limit for customer {} to {}", customerId, request.newMaxAmount());
        return toLoanLimitResponse(limit);
    }

    public Customer findCustomerById(UUID id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new CustomerNotFoundException(id));
    }

    /**
     * Reserves {@code amount} against the customer's available loan limit.
     * Called by the Loan module at disbursement time. Kept here — rather than
     * letting Loan touch LoanLimitRepository directly — so the customer/loan
     * boundary stays a method call, not a shared table dependency.
     */
    @Transactional
    public void reserveLoanLimit(UUID customerId, BigDecimal amount) {
        LoanLimit limit = loanLimitRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new LoanLimitNotFoundException(customerId));
        limit.reserve(amount);
        loanLimitRepository.save(limit);
    }

    /** Releases a previously reserved amount back onto the customer's available limit. */
    @Transactional
    public void releaseLoanLimit(UUID customerId, BigDecimal amount) {
        LoanLimit limit = loanLimitRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new LoanLimitNotFoundException(customerId));
        limit.release(amount);
        loanLimitRepository.save(limit);
    }

    private CustomerResponse toResponse(Customer c) {
        return new CustomerResponse(c.getId(), c.getFullName(), c.getEmail(), c.getPhone(), c.getCreatedAt());
    }

    private LoanLimitResponse toLoanLimitResponse(LoanLimit l) {
        return new LoanLimitResponse(l.getId(), l.getCustomer().getId(), l.getMaxAmount(), l.getAvailableAmount());
    }
}