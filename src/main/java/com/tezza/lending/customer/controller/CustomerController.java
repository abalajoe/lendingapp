package com.tezza.lending.customer.controller;

import com.tezza.lending.customer.dto.CustomerDTO.*;
import com.tezza.lending.customer.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

    @PostMapping
    public ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CreateCustomerRequest request) {
        CustomerResponse response = customerService.createCustomer(request);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + response.id())).body(response);
    }

    @GetMapping
    public ResponseEntity<List<CustomerResponse>> getAllCustomers() {
        return ResponseEntity.ok(customerService.getAllCustomers());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerResponse> getCustomer(@PathVariable UUID id) {
        return ResponseEntity.ok(customerService.getCustomer(id));
    }

    @GetMapping("/{id}/loan-limit")
    public ResponseEntity<LoanLimitResponse> getLoanLimit(@PathVariable UUID id) {
        return ResponseEntity.ok(customerService.getLoanLimit(id));
    }

    @PatchMapping("/{id}/loan-limit")
    public ResponseEntity<LoanLimitResponse> updateLoanLimit(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateLoanLimitRequest request) {
        return ResponseEntity.ok(customerService.updateLoanLimit(id, request));
    }
}
