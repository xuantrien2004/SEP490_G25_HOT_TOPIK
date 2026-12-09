package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO thông tin đánh giá của học viên phục vụ kiểm duyệt hiển thị trên cổng Operation Manager.
// ===== ReviewDTO: ĐÁNH GIÁ (DỮ LIỆU MẪU CŨ) =====
// Dùng ở OperationService, ReviewService, FeedbackController
public class ReviewDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private String authorName; // tên người đánh giá
    private int rating; // số sao
    private String comment; // bình luận
    private boolean approved; // duyệt
    private String createdAt; // thời điểm tạo

    public ReviewDTO() {} // constructor rỗng (JPA / Spring cần)

    public ReviewDTO(Long id, String authorName, int rating, String comment, boolean approved, String createdAt) { // constructor
        this.id = id; // gán id
        this.authorName = authorName; // gán authorName
        this.rating = rating; // gán rating
        this.comment = comment; // gán comment
        this.approved = approved; // gán approved
        this.createdAt = createdAt; // gán createdAt
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getAuthorName() { return authorName; } // getter authorName
    public void setAuthorName(String authorName) { this.authorName = authorName; } // setter authorName

    public int getRating() { return rating; } // getter rating
    public void setRating(int rating) { this.rating = rating; } // setter rating

    public String getComment() { return comment; } // getter comment
    public void setComment(String comment) { this.comment = comment; } // setter comment

    public boolean isApproved() { return approved; } // getter approved
    public void setApproved(boolean approved) { this.approved = approved; } // setter approved

    public String getCreatedAt() { return createdAt; } // getter createdAt
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; } // setter createdAt
}
