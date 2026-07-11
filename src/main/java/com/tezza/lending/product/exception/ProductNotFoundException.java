package com.tezza.lending.product.exception;

import com.tezza.lending.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class ProductNotFoundException extends ResourceNotFoundException {
    public ProductNotFoundException(UUID id) {
        super("Product", id.toString());
    }
}
