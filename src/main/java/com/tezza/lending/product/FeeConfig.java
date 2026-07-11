package com.tezza.lending.product;

import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "fee_config")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FeeConfig {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FeeType feeType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FeeCalculationMethod calcMethod;

    /** Fixed amount, or percentage (e.g. 2.5 = 2.5%) depending on calcMethod */
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal value;

    /**
     * Only relevant for LATE fees: how many days after the due date
     * this fee triggers. Null for SERVICE and DAILY fees.
     */
    private Integer daysAfterDue;
}
