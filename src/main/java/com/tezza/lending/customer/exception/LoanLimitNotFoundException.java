package com.tezza.lending.customer.exception;

import com.tezza.lending.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class LoanLimitNotFoundException extends ResourceNotFoundException {
    public LoanLimitNotFoundException(UUID customerId) {
        super("LoanLimit", customerId.toString());
    }
}
