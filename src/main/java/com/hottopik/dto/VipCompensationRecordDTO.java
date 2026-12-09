package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO ghi nhận lịch sử cấp bù ngày VIP và Xu thưởng cho học viên (Operation & Admin).
// ===== VipCompensationRecordDTO: 1 LẦN CẤP BÙ VIP CHO TRANG OPERATION =====
// Tạo ở OperationService; hiển thị ở OperationPortalController
public class VipCompensationRecordDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private Long userId; // id học viên / người dùng
    private String userName; // tên người dùng
    private String userEmail; // email người dùng
    private int daysGranted; // cấp số ngày
    private int coinsGranted; // cấp xu
    private String reason; // lý do
    private String actorName; // tên người thực hiện
    private String actorRole; // vai trò người thực hiện
    private String createdAt; // thời điểm tạo

    public VipCompensationRecordDTO() {} // constructor rỗng (JPA / Spring cần)

    public VipCompensationRecordDTO(Long id, Long userId, String userName, String userEmail, // constructor
                                    int daysGranted, int coinsGranted, String reason, // số ngày, số xu, lý do
                                    String actorName, String actorRole, String createdAt) { // người thực hiện, vai trò, lúc tạo
        this.id = id; // gán id
        this.userId = userId; // gán userId
        this.userName = userName; // gán userName
        this.userEmail = userEmail; // gán userEmail
        this.daysGranted = daysGranted; // gán daysGranted
        this.coinsGranted = coinsGranted; // gán coinsGranted
        this.reason = reason; // gán reason
        this.actorName = actorName; // gán actorName
        this.actorRole = actorRole; // gán actorRole
        this.createdAt = createdAt; // gán createdAt
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public Long getUserId() { return userId; } // getter userId
    public void setUserId(Long userId) { this.userId = userId; } // setter userId

    public String getUserName() { return userName; } // getter userName
    public void setUserName(String userName) { this.userName = userName; } // setter userName

    public String getUserEmail() { return userEmail; } // getter userEmail
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; } // setter userEmail

    public int getDaysGranted() { return daysGranted; } // getter daysGranted
    public void setDaysGranted(int daysGranted) { this.daysGranted = daysGranted; } // setter daysGranted

    public int getCoinsGranted() { return coinsGranted; } // getter coinsGranted
    public void setCoinsGranted(int coinsGranted) { this.coinsGranted = coinsGranted; } // setter coinsGranted

    public String getReason() { return reason; } // getter reason
    public void setReason(String reason) { this.reason = reason; } // setter reason

    public String getActorName() { return actorName; } // getter actorName
    public void setActorName(String actorName) { this.actorName = actorName; } // setter actorName

    public String getActorRole() { return actorRole; } // getter actorRole
    public void setActorRole(String actorRole) { this.actorRole = actorRole; } // setter actorRole

    public String getCreatedAt() { return createdAt; } // getter createdAt
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; } // setter createdAt
}
