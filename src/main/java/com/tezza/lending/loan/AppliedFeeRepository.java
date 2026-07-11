package com.tezza.lending.loan;

import com.tezza.lending.common.FeeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface AppliedFeeRepository extends JpaRepository<AppliedFee, UUID> {
    List<AppliedFee> findByLoanId(UUID loanId);

    /** Check if a daily fee was already applied on a given date to avoid double-charging */
    boolean existsByLoanIdAndFeeTypeAndAppliedDate(UUID loanId, FeeType feeType, LocalDate appliedDate);
}