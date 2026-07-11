package com.tezza.lending.product;

import com.tezza.lending.common.FeeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface FeeConfigRepository extends JpaRepository<FeeConfig, UUID> {
    List<FeeConfig> findByProductId(UUID productId);
    List<FeeConfig> findByProductIdAndFeeType(UUID productId, FeeType feeType);
}