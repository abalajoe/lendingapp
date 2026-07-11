package com.tezza.lending.loan;

import com.tezza.lending.common.BillingCycleType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface BillingCycleRepository extends JpaRepository<BillingCycle, UUID> {
    Optional<BillingCycle> findByCustomerIdAndCycleType(UUID customerId, BillingCycleType cycleType);
}
