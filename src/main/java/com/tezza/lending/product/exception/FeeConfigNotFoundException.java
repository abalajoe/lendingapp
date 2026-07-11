package com.tezza.lending.product.exception;

import com.tezza.lending.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class FeeConfigNotFoundException extends ResourceNotFoundException {
    public FeeConfigNotFoundException(UUID id) {
        super("FeeConfig", id.toString());
    }
}
