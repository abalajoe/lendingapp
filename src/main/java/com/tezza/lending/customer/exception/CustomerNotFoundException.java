package com.tezza.lending.customer.exception;

import com.tezza.lending.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class CustomerNotFoundException extends ResourceNotFoundException {
    public CustomerNotFoundException(UUID id) {
        super("Customer", id.toString());
    }
}
