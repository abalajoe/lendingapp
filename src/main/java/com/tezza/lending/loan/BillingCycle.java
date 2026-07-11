package com.tezza.lending.loan;

import com.tezza.lending.common.BillingCycleType;
import com.tezza.lending.customer.Customer;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "billing_cycle")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BillingCycle {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BillingCycleType cycleType;

    /** Only set when cycleType = CONSOLIDATED */
    private LocalDate consolidatedDueDate;
}
