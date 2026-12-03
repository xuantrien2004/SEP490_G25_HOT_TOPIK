package com.hottopik.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

@Entity
@Table(name = "coin_transactions", schema = "dbo",
        uniqueConstraints = @UniqueConstraint(name = "UQ_coin_transactions_ref", columnNames = {"user_id", "reference_key"}))
@Getter
@Setter
@NoArgsConstructor
public class CoinTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "amount", nullable = false)
    private int amount;

    @Column(name = "balance_after", nullable = false)
    private int balanceAfter;

    @Column(name = "tx_type", nullable = false, length = 20)
    private String txType; // EARN | REDEEM

    @Column(name = "item_code", nullable = false, length = 50)
    private String itemCode;

    @Column(name = "reference_key", nullable = false, length = 150)
    private String referenceKey;

    @Nationalized
    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public CoinTransaction(Long userId, int amount, int balanceAfter, String txType,
                           String itemCode, String referenceKey, String description) {
        this.userId = userId;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.txType = txType;
        this.itemCode = itemCode;
        this.referenceKey = referenceKey;
        this.description = description;
        this.createdAt = LocalDateTime.now();
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
