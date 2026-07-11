package com.tezza.lending.loan;

import com.tezza.lending.loan.Installment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface InstallmentRepository extends JpaRepository<Installment, UUID> {

    List<Installment> findByLoanIdOrderBySequence(UUID loanId);

    List<Installment> findByLoanIdAndPaidFalseOrderBySequence(UUID loanId);

    /** Unpaid installments past their due date — used by sweep job */
    @Query("SELECT i FROM Installment i WHERE i.paid = false AND i.dueDate < :today")
    List<Installment> findOverdueInstallments(@Param("today") LocalDate today);
}