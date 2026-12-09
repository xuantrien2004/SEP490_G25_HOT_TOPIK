package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// ===== NotificationDTO: THÔNG BÁO (DỮ LIỆU TRONG BỘ NHỚ) =====
// Dùng ở NotificationService
public class NotificationDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private Long userId; // null if broadcast to group
    private String userEmail; // email người dùng
    private String title; // tiêu đề
    private String content; // nội dung
    private String category; // ANNOUNCEMENT, SYSTEM, STUDY, WRITING, VIP
    private String icon; // 📢, ✍️, ⏰, 👑, 🪙, etc.
    private String linkUrl; // đường dẫn đường dẫn
    private boolean read; // đã đọc
    private String createdAt; // thời điểm tạo
    private String targetAudience; // ALL, VIP, FREE, TOPIK_I, TOPIK_II, SPECIFIC

    public NotificationDTO() {} // constructor rỗng (JPA / Spring cần)

    public NotificationDTO(Long id, Long userId, String userEmail, String title, String content, // constructor
                           String category, String icon, String linkUrl, boolean read, // loại, biểu tượng, link, đã đọc
                           String createdAt, String targetAudience) { // lúc tạo, đối tượng nhận
        this.id = id; // gán id
        this.userId = userId; // gán userId
        this.userEmail = userEmail; // gán userEmail
        this.title = title; // gán title
        this.content = content; // gán content
        this.category = category; // gán category
        this.icon = icon; // gán icon
        this.linkUrl = linkUrl; // gán linkUrl
        this.read = read; // gán read
        this.createdAt = createdAt; // gán createdAt
        this.targetAudience = targetAudience; // gán targetAudience
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public Long getUserId() { return userId; } // getter userId
    public void setUserId(Long userId) { this.userId = userId; } // setter userId

    public String getUserEmail() { return userEmail; } // getter userEmail
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; } // setter userEmail

    public String getTitle() { return title; } // getter title
    public void setTitle(String title) { this.title = title; } // setter title

    public String getContent() { return content; } // getter content
    public void setContent(String content) { this.content = content; } // setter content

    public String getCategory() { return category; } // getter category
    public void setCategory(String category) { this.category = category; } // setter category

    public String getIcon() { return icon; } // getter icon
    public void setIcon(String icon) { this.icon = icon; } // setter icon

    public String getLinkUrl() { return linkUrl; } // getter linkUrl
    public void setLinkUrl(String linkUrl) { this.linkUrl = linkUrl; } // setter linkUrl

    public boolean isRead() { return read; } // getter read
    public void setRead(boolean read) { this.read = read; } // setter read

    public String getCreatedAt() { return createdAt; } // getter createdAt
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; } // setter createdAt

    public String getTargetAudience() { return targetAudience; } // getter targetAudience
    public void setTargetAudience(String targetAudience) { this.targetAudience = targetAudience; } // setter targetAudience
}
