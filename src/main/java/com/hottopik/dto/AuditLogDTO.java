package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO lưu thông tin một bản ghi nhật ký thao tác hệ thống (Audit Log) hiển thị cho Admin và Operation Manager.
// ===== AuditLogDTO: 1 DÒNG AUDIT LOG =====
// Tạo / đọc ở AdminSystemService; hiển thị ở tab Audit Log
public class AuditLogDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private String actorName; // tên người thực hiện
    private String actorRole; // vai trò người thực hiện
    private String action; // hành động
    private String targetEntity; // đối tượng bị tác động
    private String details; // chi tiết
    private String ipAddress; // địa chỉ IP
    private String targetUrl; // đường dẫn mục tiêu
    private String timestamp; // thời điểm (chuỗi)

    public AuditLogDTO() {} // constructor rỗng (JPA / Spring cần)

    public AuditLogDTO(Long id, String actorName, String actorRole, String action, String targetEntity, String details, String ipAddress, String timestamp) { // constructor không có URL
        this(id, actorName, actorRole, action, targetEntity, details, ipAddress, null, timestamp); // gọi constructor đầy đủ với targetUrl = null
    }

    public AuditLogDTO(Long id, String actorName, String actorRole, String action, String targetEntity, String details, String ipAddress, String targetUrl, String timestamp) { // constructor đầy đủ
        this.id = id; // gán id
        this.actorName = actorName; // gán actorName
        this.actorRole = actorRole; // gán actorRole
        this.action = action; // gán action
        this.targetEntity = targetEntity; // gán targetEntity
        this.details = details; // gán details
        this.ipAddress = ipAddress; // gán ipAddress
        this.targetUrl = targetUrl; // gán targetUrl
        this.timestamp = timestamp; // gán timestamp
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getActorName() { return actorName; } // getter actorName
    public void setActorName(String actorName) { this.actorName = actorName; } // setter actorName

    public String getActorRole() { return actorRole; } // getter actorRole
    public void setActorRole(String actorRole) { this.actorRole = actorRole; } // setter actorRole

    public String getAction() { return action; } // getter action
    public void setAction(String action) { this.action = action; } // setter action

    public String getTargetEntity() { return targetEntity; } // getter targetEntity
    public void setTargetEntity(String targetEntity) { this.targetEntity = targetEntity; } // setter targetEntity

    public String getDetails() { return details; } // getter details
    public void setDetails(String details) { this.details = details; } // setter details

    public String getIpAddress() { return ipAddress; } // getter ipAddress
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; } // setter ipAddress

    public String getTargetUrl() { return targetUrl; } // getter targetUrl
    public void setTargetUrl(String targetUrl) { this.targetUrl = targetUrl; } // setter targetUrl

    public String getTimestamp() { return timestamp; } // getter timestamp
    public void setTimestamp(String timestamp) { this.timestamp = timestamp; } // setter timestamp
}
