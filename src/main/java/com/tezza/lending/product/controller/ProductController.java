package com.tezza.lending.product.controller;

import com.tezza.lending.product.dto.ProductDTO.*;
import com.tezza.lending.product.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody CreateProductRequest request) {
        ProductResponse response = productService.createProduct(request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + response.id())).body(response);
    }

    @GetMapping
    public ResponseEntity<List<ProductResponse>> getAllProducts() {
        return ResponseEntity.ok(productService.getAllProducts());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getProduct(@PathVariable UUID id) {
        return ResponseEntity.ok(productService.getProduct(id));
    }

    @PostMapping("/{id}/fees")
    public ResponseEntity<ProductResponse> addFeeConfig(
            @PathVariable UUID id,
            @Valid @RequestBody FeeConfigRequest request) {
        return ResponseEntity.ok(productService.addFeeConfig(id, request));
    }

    @DeleteMapping("/{id}/fees/{feeConfigId}")
    public ResponseEntity<ProductResponse> removeFeeConfig(
            @PathVariable UUID id,
            @PathVariable UUID feeConfigId) {
        return ResponseEntity.ok(productService.removeFeeConfig(id, feeConfigId));
    }
}
