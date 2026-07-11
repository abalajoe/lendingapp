package com.tezza.lending.loan.exception;

import com.tezza.lending.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class LoanNotFoundException extends ResourceNotFoundException {
    public LoanNotFoundException(UUID id) {
        super("Loan", id.toString());
    }
}
