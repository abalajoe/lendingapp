package com.tezza.lending.product;

import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.TenureType;
import com.tezza.lending.common.exception.BusinessException;
import com.tezza.lending.product.dto.ProductDTO.*;
import com.tezza.lending.product.exception.FeeConfigNotFoundException;
import com.tezza.lending.product.exception.ProductNotFoundException;
import com.tezza.lending.product.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    private ProductService productService;

    @BeforeEach
    void setUp() {
        productService = new ProductService(productRepository);
    }

    @Test
    void createProduct_persistsProductWithFeeConfigs() {
        CreateProductRequest request = new CreateProductRequest(
                "30 Day Salary Advance", TenureType.DAYS, 30, false,
                List.of(
                        new FeeConfigRequest(FeeType.SERVICE, FeeCalculationMethod.PERCENTAGE, new BigDecimal("2.5"), null),
                        new FeeConfigRequest(FeeType.LATE, FeeCalculationMethod.FIXED, new BigDecimal("500"), 5)
                ));

        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            p.setCreatedAt(Instant.now());
            p.getFeeConfigs().forEach(fc -> fc.setId(UUID.randomUUID()));
            return p;
        });

        ProductResponse response = productService.createProduct(request);

        assertThat(response.name()).isEqualTo("30 Day Salary Advance");
        assertThat(response.feeConfigs()).hasSize(2);
        assertThat(response.feeConfigs())
                .extracting(FeeConfigResponse::feeType)
                .containsExactlyInAnyOrder(FeeType.SERVICE, FeeType.LATE);
    }

    @Test
    void createProduct_rejectsLateFeeWithoutDaysAfterDue() {
        CreateProductRequest request = new CreateProductRequest(
                "Bad Product", TenureType.DAYS, 30, false,
                List.of(new FeeConfigRequest(FeeType.LATE, FeeCalculationMethod.FIXED, new BigDecimal("500"), null)));

        assertThatThrownBy(() -> productService.createProduct(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("daysAfterDue");

        verify(productRepository, never()).save(any());
    }

    @Test
    void createProduct_rejectsNonLateFeeWithDaysAfterDue() {
        CreateProductRequest request = new CreateProductRequest(
                "Bad Product", TenureType.DAYS, 30, false,
                List.of(new FeeConfigRequest(FeeType.SERVICE, FeeCalculationMethod.FIXED, new BigDecimal("100"), 5)));

        assertThatThrownBy(() -> productService.createProduct(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not specify daysAfterDue");

        verify(productRepository, never()).save(any());
    }

    @Test
    void createProduct_allowsProductWithNoFeeConfigs() {
        CreateProductRequest request = new CreateProductRequest(
                "No Fee Product", TenureType.MONTHS, 3, true, null);

        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            p.setCreatedAt(Instant.now());
            return p;
        });

        ProductResponse response = productService.createProduct(request);

        assertThat(response.feeConfigs()).isEmpty();
    }

    @Test
    void getProduct_throwsWhenNotFound() {
        UUID id = UUID.randomUUID();
        when(productRepository.findByIdWithFees(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProduct(id))
                .isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    void addFeeConfig_appendsToExistingProductWithoutTouchingOthers() {
        UUID productId = UUID.randomUUID();
        Product product = Product.builder()
                .id(productId).name("Existing").tenureType(TenureType.DAYS).tenureValue(30)
                .installment(false).createdAt(Instant.now()).build();
        product.addFeeConfig(FeeConfig.builder().id(UUID.randomUUID())
                .feeType(FeeType.SERVICE).calcMethod(FeeCalculationMethod.FIXED)
                .value(new BigDecimal("100")).build());

        when(productRepository.findByIdWithFees(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        FeeConfigRequest newFee = new FeeConfigRequest(FeeType.DAILY, FeeCalculationMethod.FIXED, new BigDecimal("10"), null);
        ProductResponse response = productService.addFeeConfig(productId, newFee);

        assertThat(response.feeConfigs()).hasSize(2);
        assertThat(response.feeConfigs())
                .extracting(FeeConfigResponse::feeType)
                .containsExactlyInAnyOrder(FeeType.SERVICE, FeeType.DAILY);
    }

    @Test
    void removeFeeConfig_removesOnlyTheTargetedFee() {
        UUID productId = UUID.randomUUID();
        UUID keepId = UUID.randomUUID();
        UUID removeId = UUID.randomUUID();
        Product product = Product.builder()
                .id(productId).name("Existing").tenureType(TenureType.DAYS).tenureValue(30)
                .installment(false).createdAt(Instant.now()).build();
        product.addFeeConfig(FeeConfig.builder().id(keepId)
                .feeType(FeeType.SERVICE).calcMethod(FeeCalculationMethod.FIXED).value(BigDecimal.TEN).build());
        product.addFeeConfig(FeeConfig.builder().id(removeId)
                .feeType(FeeType.DAILY).calcMethod(FeeCalculationMethod.FIXED).value(BigDecimal.ONE).build());

        when(productRepository.findByIdWithFees(productId)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = productService.removeFeeConfig(productId, removeId);

        assertThat(response.feeConfigs()).hasSize(1);
        assertThat(response.feeConfigs().get(0).id()).isEqualTo(keepId);
    }

    @Test
    void removeFeeConfig_throwsWhenFeeConfigDoesNotBelongToProduct() {
        UUID productId = UUID.randomUUID();
        Product product = Product.builder()
                .id(productId).name("Existing").tenureType(TenureType.DAYS).tenureValue(30)
                .installment(false).createdAt(Instant.now()).build();
        when(productRepository.findByIdWithFees(productId)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> productService.removeFeeConfig(productId, UUID.randomUUID()))
                .isInstanceOf(FeeConfigNotFoundException.class);

        verify(productRepository, never()).save(any());
    }
}
