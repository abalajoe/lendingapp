package com.tezza.lending.product;

import com.tezza.lending.product.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductRepository extends JpaRepository<Product, UUID> {

    /** Eagerly fetch fee configs to avoid N+1 when building loan products */
    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.feeConfigs WHERE p.id = :id")
    Optional<Product> findByIdWithFees(UUID id);
}