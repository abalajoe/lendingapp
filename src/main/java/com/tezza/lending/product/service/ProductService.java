package com.tezza.lending.product.service;

import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.exception.BusinessException;
import com.tezza.lending.product.FeeConfig;
import com.tezza.lending.product.Product;
import com.tezza.lending.product.ProductRepository;
import com.tezza.lending.product.dto.ProductDTO.*;
import com.tezza.lending.product.exception.FeeConfigNotFoundException;
import com.tezza.lending.product.exception.ProductNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        Product product = Product.builder()
                .name(request.name())
                .tenureType(request.tenureType())
                .tenureValue(request.tenureValue())
                .installment(request.installment())
                .build();

        if (request.feeConfigs() != null) {
            Product finalProduct = product;
            request.feeConfigs().forEach(feeRequest -> finalProduct.addFeeConfig(toFeeConfig(feeRequest)));
        }

        product = productRepository.save(product);
        log.info("Created product {} ({}) with {} fee config(s)",
                product.getId(), product.getName(), product.getFeeConfigs().size());
        return toResponse(product);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(UUID id) {
        return toResponse(findProductWithFeesById(id));
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProducts() {
        return productRepository.findAll().stream().map(this::toResponse).toList();
    }

    /**
     * Adds a new fee type to an existing product without requiring any schema
     * change — fee configuration lives in its own table precisely so this is
     * a plain insert, not a migration.
     */
    @Transactional
    public ProductResponse addFeeConfig(UUID productId, FeeConfigRequest request) {
        Product product = findProductWithFeesById(productId);
        product.addFeeConfig(toFeeConfig(request));
        product = productRepository.save(product);
        log.info("Added {} fee to product {}", request.feeType(), productId);
        return toResponse(product);
    }

    @Transactional
    public ProductResponse removeFeeConfig(UUID productId, UUID feeConfigId) {
        Product product = findProductWithFeesById(productId);
        FeeConfig feeConfig = product.getFeeConfigs().stream()
                .filter(fc -> fc.getId().equals(feeConfigId))
                .findFirst()
                .orElseThrow(() -> new FeeConfigNotFoundException(feeConfigId));

        product.getFeeConfigs().remove(feeConfig);
        product = productRepository.save(product);
        log.info("Removed fee config {} from product {}", feeConfigId, productId);
        return toResponse(product);
    }

    public Product findProductWithFeesById(UUID id) {
        return productRepository.findByIdWithFees(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    private FeeConfig toFeeConfig(FeeConfigRequest request) {
        validateFeeConfig(request);
        return FeeConfig.builder()
                .feeType(request.feeType())
                .calcMethod(request.calcMethod())
                .value(request.value())
                .daysAfterDue(request.daysAfterDue())
                .build();
    }

    /**
     * daysAfterDue only makes sense for LATE fees (the trigger point after
     * the due date). Rejecting it elsewhere keeps the audit trail in
     * AppliedFee unambiguous later on.
     */
    private void validateFeeConfig(FeeConfigRequest request) {
        boolean isLate = request.feeType() == FeeType.LATE;
        if (isLate && (request.daysAfterDue() == null || request.daysAfterDue() <= 0)) {
            throw new BusinessException("LATE fees require a positive daysAfterDue trigger");
        }
        if (!isLate && request.daysAfterDue() != null) {
            throw new BusinessException(request.feeType() + " fees must not specify daysAfterDue");
        }
    }

    private ProductResponse toResponse(Product p) {
        List<FeeConfigResponse> fees = p.getFeeConfigs().stream()
                .map(fc -> new FeeConfigResponse(fc.getId(), fc.getFeeType(), fc.getCalcMethod(), fc.getValue(), fc.getDaysAfterDue()))
                .toList();
        return new ProductResponse(p.getId(), p.getName(), p.getTenureType(), p.getTenureValue(),
                p.isInstallment(), fees, p.getCreatedAt());
    }
}
