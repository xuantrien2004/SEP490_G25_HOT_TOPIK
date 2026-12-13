package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

import java.time.LocalDateTime; // ngày giờ

// ===== CoinTransaction: BẢNG coin_transactions (LỊCH SỬ CỘNG / TRỪ XU) =====
// Ghi ở CoinService; hiển thị ở LearnerController (trang ví xu)
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "coin_transactions", schema = "dbo", // ánh xạ tới bảng coin_transactions
        uniqueConstraints = @UniqueConstraint(name = "UQ_coin_transactions_ref", columnNames = {"user_id", "reference_key"})) // (user, khoá tham chiếu) không trùng: chống cộng / trừ xu 2 lần
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class CoinTransaction { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "user_id", nullable = false) // cột user_id, bắt buộc
    private Long userId; // id học viên / người dùng

    @Column(name = "amount", nullable = false) // cột amount, bắt buộc
    private int amount; // số tiền

    @Column(name = "balance_after", nullable = false) // cột balance_after, bắt buộc
    private int balanceAfter; // sau số dư

    @Column(name = "tx_type", nullable = false, length = 20) // cột tx_type, bắt buộc, tối đa 20 ký tự
    private String txType; // EARN | REDEEM

    @Column(name = "item_code", nullable = false, length = 50) // cột item_code, bắt buộc, tối đa 50 ký tự
    private String itemCode; // mã mục

    @Column(name = "reference_key", nullable = false, length = 150) // cột reference_key, bắt buộc, tối đa 150 ký tự
    private String referenceKey; // khoá tham chiếu (vd "REPORT#12")

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "description", length = 500) // cột description, tối đa 500 ký tự
    private String description; // mô tả

    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt = LocalDateTime.now(); // thời điểm tạo (mặc định LocalDateTime.now())

    // ===== CONSTRUCTOR ĐẦY ĐỦ =====
    // Gọi từ CoinService khi cộng / trừ xu
    public CoinTransaction(Long userId, int amount, int balanceAfter, String txType, // userId, số xu (+/-), số dư sau, loại EARN / REDEEM
                           String itemCode, String referenceKey, String description) { // mã vật phẩm, khoá tham chiếu, mô tả
        this.userId = userId; // gán userId
        this.amount = amount; // gán amount
        this.balanceAfter = balanceAfter; // gán balanceAfter
        this.txType = txType; // gán txType
        this.itemCode = itemCode; // gán itemCode
        this.referenceKey = referenceKey; // gán referenceKey
        this.description = description; // gán description
        this.createdAt = LocalDateTime.now(); // thời điểm tạo = bây giờ
    }

    @PrePersist // JPA tự gọi trước khi INSERT
    void onCreate() { // gán giá trị mặc định trước khi INSERT
        if (createdAt == null) createdAt = LocalDateTime.now(); // chưa có thì gán = bây giờ
    }
}
