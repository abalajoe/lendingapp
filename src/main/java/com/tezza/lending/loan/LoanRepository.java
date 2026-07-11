package com.tezza.lending.loan;

import com.tezza.lending.common.LoanState;
import com.tezza.lending.loan.Loan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoanRepository extends JpaRepository<Loan, UUID> {

    List<Loan> findByCustomerId(UUID customerId);

    List<Loan> findByCustomerIdAndState(UUID customerId, LoanState state);

    /** Used by sweep job: all OPEN loans whose due date has passed */
    @Query("SELECT l FROM Loan l WHERE l.state = 'OPEN' AND l.dueDate < :today")
    List<Loan> findOverdueLoans(@Param("today") LocalDate today);

    /** Used by due date reminder job: loans due within the next N days */
    @Query("SELECT l FROM Loan l WHERE l.state = 'OPEN' AND l.dueDate BETWEEN :from AND :to")
    List<Loan> findLoansDueBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Fetch loan with all child collections eagerly — used when processing repayments */
    @Query("""
            SELECT DISTINCT l FROM Loan l
            LEFT JOIN FETCH l.installments
            LEFT JOIN FETCH l.repayments
            LEFT JOIN FETCH l.appliedFees
            WHERE l.id = :id
            """)
    Optional<Loan> findByIdWithDetails(@Param("id") UUID id);

    List<Loan> findByState(LoanState state);

    List<Loan> findByStateIn(List<LoanState> states);
}