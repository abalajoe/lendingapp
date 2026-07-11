package com.tezza.lending.loan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RepaymentRepository extends JpaRepository<Repayment, UUID> {
    List<Repayment> findByLoanIdOrderByPaidDateAsc(UUID loanId);
}