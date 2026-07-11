package com.tezza.lending.customer;

import com.tezza.lending.common.exception.BusinessException;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "loan_limit")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoanLimit {

    @Id
    @GeneratedValue
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false, unique = true)
    private Customer customer;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal maxAmount;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal availableAmount;

    public void reserve(BigDecimal amount) {
        if (amount.compareTo(this.availableAmount) > 0) {
            throw new BusinessException("Requested amount exceeds available loan limit");
        }
        this.availableAmount = this.availableAmount.subtract(amount);
    }

    public void release(BigDecimal amount) {
        this.availableAmount = this.availableAmount.add(amount);
        if (this.availableAmount.compareTo(this.maxAmount) > 0) {
            this.availableAmount = this.maxAmount;
        }
    }
}

