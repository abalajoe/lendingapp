package com.tezza.lending.customer;

import com.tezza.lending.common.exception.BusinessException;
import com.tezza.lending.common.exception.ResourceNotFoundException;
import com.tezza.lending.customer.dto.CustomerDTO.*;
import com.tezza.lending.customer.repository.CustomerRepository;
import com.tezza.lending.customer.repository.LoanLimitRepository;
import com.tezza.lending.customer.service.CustomerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private LoanLimitRepository loanLimitRepository;

    private CustomerService customerService;

    @BeforeEach
    void setUp() {
        customerService = new CustomerService(customerRepository, loanLimitRepository);
    }

    @Test
    void createCustomer_persistsCustomerAndInitialLoanLimit() {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Jane Doe", "jane@example.com", "+254712345678", new BigDecimal("50000.00"));

        when(customerRepository.existsByEmail(request.email())).thenReturn(false);
        when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> {
            Customer c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            c.setCreatedAt(Instant.now());
            return c;
        });
        when(loanLimitRepository.save(any(LoanLimit.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomerResponse response = customerService.createCustomer(request);

        assertThat(response.fullName()).isEqualTo("Jane Doe");
        assertThat(response.email()).isEqualTo("jane@example.com");

        ArgumentCaptor<LoanLimit> limitCaptor = ArgumentCaptor.forClass(LoanLimit.class);
        verify(loanLimitRepository).save(limitCaptor.capture());
        LoanLimit savedLimit = limitCaptor.getValue();
        assertThat(savedLimit.getMaxAmount()).isEqualByComparingTo("50000.00");
        assertThat(savedLimit.getAvailableAmount()).isEqualByComparingTo("50000.00");
    }

    @Test
    void createCustomer_rejectsDuplicateEmail() {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Jane Doe", "jane@example.com", null, new BigDecimal("50000.00"));
        when(customerRepository.existsByEmail(request.email())).thenReturn(true);

        assertThatThrownBy(() -> customerService.createCustomer(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already exists");

        verify(customerRepository, never()).save(any());
        verifyNoInteractions(loanLimitRepository);
    }

    @Test
    void getCustomer_throwsWhenNotFound() {
        UUID id = UUID.randomUUID();
        when(customerRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getCustomer(id))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getAllCustomers_mapsEntitiesToResponses() {
        Customer c1 = Customer.builder().id(UUID.randomUUID()).fullName("A").email("a@x.com")
                .createdAt(Instant.now()).build();
        Customer c2 = Customer.builder().id(UUID.randomUUID()).fullName("B").email("b@x.com")
                .createdAt(Instant.now()).build();
        when(customerRepository.findAll()).thenReturn(List.of(c1, c2));

        List<CustomerResponse> responses = customerService.getAllCustomers();

        assertThat(responses).hasSize(2)
                .extracting(CustomerResponse::fullName)
                .containsExactly("A", "B");
    }

    @Test
    void updateLoanLimit_increasesAvailableAmountByTheSameDelta() {
        UUID customerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();
        LoanLimit existing = LoanLimit.builder()
                .id(UUID.randomUUID())
                .customer(customer)
                .maxAmount(new BigDecimal("50000.00"))
                .availableAmount(new BigDecimal("30000.00")) // 20000 already utilised
                .build();

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(loanLimitRepository.findByCustomerId(customerId)).thenReturn(Optional.of(existing));
        when(loanLimitRepository.save(any(LoanLimit.class))).thenAnswer(inv -> inv.getArgument(0));

        LoanLimitResponse response = customerService.updateLoanLimit(
                customerId, new UpdateLoanLimitRequest(new BigDecimal("80000.00")));

        // max increased by 30000, available should increase by the same delta: 30000 + 30000 = 60000
        assertThat(response.maxAmount()).isEqualByComparingTo("80000.00");
        assertThat(response.availableAmount()).isEqualByComparingTo("60000.00");
    }

    @Test
    void updateLoanLimit_rejectsNewLimitBelowCurrentlyUtilisedAmount() {
        UUID customerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();
        // 40000 utilised out of 50000 max
        LoanLimit existing = LoanLimit.builder()
                .id(UUID.randomUUID())
                .customer(customer)
                .maxAmount(new BigDecimal("50000.00"))
                .availableAmount(new BigDecimal("10000.00"))
                .build();

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(loanLimitRepository.findByCustomerId(customerId)).thenReturn(Optional.of(existing));

        // Dropping max to 30000 while 40000 is utilised should fail (available would go negative)
        assertThatThrownBy(() -> customerService.updateLoanLimit(
                customerId, new UpdateLoanLimitRequest(new BigDecimal("30000.00"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("lower than currently utilised amount");

        verify(loanLimitRepository, never()).save(any());
    }

    @Test
    void getLoanLimit_throwsWhenCustomerHasNoLimitRecord() {
        UUID customerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(loanLimitRepository.findByCustomerId(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getLoanLimit(customerId))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
