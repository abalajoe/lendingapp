package com.tezza.lending.loan;

import com.tezza.lending.common.LoanState;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.product.Product;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "loan")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Loan {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "billing_cycle_id")
    private BillingCycle billingCycle;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal principal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LoanState state;

    @Column(nullable = false)
    private LocalDate originationDate;

    /**
     * For lump-sum loans this is the single due date.
     * For installment loans, the individual due dates live on Installment;
     * this field still represents the final due date of the loan.
     */
    @Column(nullable = false)
    private LocalDate dueDate;

    @Builder.Default
    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Installment> installments = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Repayment> repayments = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AppliedFee> appliedFees = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
        if (this.state == null) {
            this.state = LoanState.OPEN;
        }
    }

    public void addInstallment(Installment installment) {
        installment.setLoan(this);
        this.installments.add(installment);
    }

    public void addRepayment(Repayment repayment) {
        repayment.setLoan(this);
        this.repayments.add(repayment);
    }

    public void addAppliedFee(AppliedFee fee) {
        fee.setLoan(this);
        this.appliedFees.add(fee);
    }

    /** Sum of principal + all applied fees, minus all repayments received so far. */
    public BigDecimal outstandingBalance() {
        BigDecimal totalFees = appliedFees.stream()
                .map(AppliedFee::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalRepaid = repayments.stream()
                .map(Repayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return principal.add(totalFees).subtract(totalRepaid);
    }
}
