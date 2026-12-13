package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO thông báo hệ thống do Operation Manager soạn và phát tới nhóm đối tượng hoặc học viên đích danh.
// ===== AnnouncementDTO: THÔNG BÁO CHUNG CỦA OPERATION =====
// Tạo / gửi ở OperationService; hiển thị ở OperationPortalController
public class AnnouncementDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private String title; // tiêu đề
    private String content; // nội dung
    private String targetAudience; // ALL, VIP, FREE, TOPIK_I, TOPIK_II, SPECIFIC
    private String targetAudienceLabel; // nhãn đối tượng nhận
    private Long targetUserId; // id người dùng mục tiêu
    private String targetUserName; // tên người dùng mục tiêu
    private String authorName; // tên người gửi
    private String sentAt; // lúc gửi

    public AnnouncementDTO() {} // constructor rỗng (JPA / Spring cần)

    public AnnouncementDTO(Long id, String title, String content, String targetAudience, String authorName, String sentAt) { // constructor gửi theo nhóm
        this.id = id; // gán id
        this.title = title; // gán title
        this.content = content; // gán content
        this.targetAudience = targetAudience; // gán targetAudience
        this.targetAudienceLabel = parseAudienceLabel(targetAudience); // tính nhãn đối tượng → AnnouncementDTO.parseAudienceLabel() dòng 48
        this.authorName = authorName; // gán authorName
        this.sentAt = sentAt; // gán sentAt
    }

    public AnnouncementDTO(Long id, String title, String content, String targetAudience, // constructor gửi đích danh 1 học viên
                           Long targetUserId, String targetUserName, String authorName, String sentAt) { // id + tên học viên, người gửi, thời gian
        this.id = id; // gán id
        this.title = title; // gán title
        this.content = content; // gán content
        this.targetAudience = targetAudience; // gán targetAudience
        this.targetAudienceLabel = parseAudienceLabel(targetAudience); // tính nhãn đối tượng → AnnouncementDTO.parseAudienceLabel() dòng 48
        this.targetUserId = targetUserId; // gán targetUserId
        this.targetUserName = targetUserName; // gán targetUserName
        this.authorName = authorName; // gán authorName
        this.sentAt = sentAt; // gán sentAt
    }

    // Chuyển đổi mã nhóm người nhận (ALL, VIP, FREE, TOPIK_I, TOPIK_II, SPECIFIC) sang nhãn tiếng Việt.
    // ===== MÃ ĐỐI TƯỢNG -> NHÃN TIẾNG VIỆT =====
    public static String parseAudienceLabel(String code) { // code = ALL / VIP / FREE / TOPIK_I / TOPIK_II / SPECIFIC
        if (code == null) return "Tất cả học viên"; // null = tất cả
        switch (code.toUpperCase()) { // theo mã
            case "VIP": // VIP
            case "VIP_ONLY": return "Chỉ thành viên VIP"; // nhãn VIP
            case "FREE": // Free
            case "FREE_ONLY": return "Học viên gói Cơ bản / Miễn phí"; // nhãn Free
            case "TOPIK_I": return "Học viên mục tiêu TOPIK I (Cấp 1-2)"; // TOPIK I
            case "TOPIK_II": return "Học viên mục tiêu TOPIK II (Cấp 3-6)"; // TOPIK II
            case "SPECIFIC": return "Học viên đích danh"; // đích danh
            default: return "Tất cả học viên (ALL)"; // mặc định tất cả
        }
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getTitle() { return title; } // getter title
    public void setTitle(String title) { this.title = title; } // setter title

    public String getContent() { return content; } // getter content
    public void setContent(String content) { this.content = content; } // setter content

    public String getTargetAudience() { return targetAudience; } // getter targetAudience
    public void setTargetAudience(String targetAudience) { // setter targetAudience
        this.targetAudience = targetAudience; // gán targetAudience
        this.targetAudienceLabel = parseAudienceLabel(targetAudience); // tính lại nhãn khi đổi đối tượng → AnnouncementDTO.parseAudienceLabel() dòng 48
    }

    public String getTargetAudienceLabel() { // getter targetAudienceLabel
        if (targetAudienceLabel == null) targetAudienceLabel = parseAudienceLabel(targetAudience); // chưa có nhãn thì tính → AnnouncementDTO.parseAudienceLabel() dòng 48
        return targetAudienceLabel; // trả targetAudienceLabel
    }
    public void setTargetAudienceLabel(String targetAudienceLabel) { this.targetAudienceLabel = targetAudienceLabel; } // setter targetAudienceLabel

    public Long getTargetUserId() { return targetUserId; } // getter targetUserId
    public void setTargetUserId(Long targetUserId) { this.targetUserId = targetUserId; } // setter targetUserId

    public String getTargetUserName() { return targetUserName; } // getter targetUserName
    public void setTargetUserName(String targetUserName) { this.targetUserName = targetUserName; } // setter targetUserName

    public String getAuthorName() { return authorName; } // getter authorName
    public void setAuthorName(String authorName) { this.authorName = authorName; } // setter authorName

    public String getSentAt() { return sentAt; } // getter sentAt
    public void setSentAt(String sentAt) { this.sentAt = sentAt; } // setter sentAt
}
