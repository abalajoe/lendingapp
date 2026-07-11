package com.tezza.lending.loan.controller;

import com.tezza.lending.loan.dto.LoanDTO.*;
import com.tezza.lending.loan.service.LoanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/loans")
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;

    @PostMapping
    public ResponseEntity<LoanResponse> disburseLoan(@Valid @RequestBody DisburseLoanRequest request) {
        LoanResponse response = loanService.disburseLoan(request);
        return ResponseEntity.created(URI.create("/api/v1/loans/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<LoanResponse> getLoan(@PathVariable UUID id) {
        return ResponseEntity.ok(loanService.getLoan(id));
    }

    /** Lists loans for a customer, e.g. GET /api/v1/loans?customerId=... */
    @GetMapping
    public ResponseEntity<List<LoanSummaryResponse>> getLoansByCustomer(@RequestParam UUID customerId) {
        return ResponseEntity.ok(loanService.getLoansByCustomer(customerId));
    }

    @PostMapping("/{id}/repayments")
    public ResponseEntity<LoanResponse> repay(@PathVariable UUID id, @Valid @RequestBody RepayLoanRequest request) {
        return ResponseEntity.ok(loanService.repay(id, request));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<LoanResponse> cancelLoan(@PathVariable UUID id) {
        return ResponseEntity.ok(loanService.cancelLoan(id));
    }

    @PostMapping("/{id}/write-off")
    public ResponseEntity<LoanResponse> writeOffLoan(@PathVariable UUID id) {
        return ResponseEntity.ok(loanService.writeOffLoan(id));
    }
}
