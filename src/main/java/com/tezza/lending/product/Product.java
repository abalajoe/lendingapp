package com.tezza.lending.product;

import com.tezza.lending.common.TenureType;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "product")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenureType tenureType;

    /** Number of DAYS or MONTHS, interpreted according to tenureType */
    @Column(nullable = false)
    private Integer tenureValue;

    /** true = repaid via installments, false = single lump sum */
    @Column(nullable = false)
    private boolean installment;

    @Builder.Default
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<FeeConfig> feeConfigs = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public void addFeeConfig(FeeConfig feeConfig) {
        feeConfig.setProduct(this);
        this.feeConfigs.add(feeConfig);
    }
}
