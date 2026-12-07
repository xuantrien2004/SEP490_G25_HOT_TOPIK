package com.hottopik.entity.subscription;

import com.hottopik.util.PaymentDateTimeUtil;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/**
 * Lần cấp bù ngày VIP (Premium) do Operation Manager / Admin thực hiện trực tiếp.
 * Số ngày được cộng thật vào bảng subscriptions (kèm dòng subscription_history tương ứng); Xu tặng kèm ghi vào coin_transactions.
 */
@Entity
@Table(name = "vip_compensations", schema = "dbo",
        indexes = @Index(name = "IX_vip_compensations_user", columnList = "user_id, created_at"))
@Getter
@Setter
@NoArgsConstructor
public class VipCompensation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private Long subscriptionId;

    @Column(name = "history_id", updatable = false)
    private Long historyId;

    @Column(name = "days_granted", nullable = false, updatable = false)
    private Integer daysGranted;

    @Column(name = "coins_granted", nullable = false, updatable = false)
    private Integer coinsGranted = 0;

    @Column(name = "old_end_date", updatable = false)
    private LocalDateTime oldEndDate;

    @Column(name = "new_end_date", updatable = false)
    private LocalDateTime newEndDate;

    @Nationalized
    @Column(length = 500, nullable = false, updatable = false)
    private String reason;

    @Nationalized
    @Column(name = "actor_name", length = 150, updatable = false)
    private String actorName;

    @Column(name = "actor_role", length = 50, updatable = false)
    private String actorRole;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = PaymentDateTimeUtil.now();
    }
}
