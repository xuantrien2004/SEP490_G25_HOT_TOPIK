package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán thời điểm sửa

import java.time.LocalDateTime; // ngày giờ

// ===== WritingCriterion: BẢNG writing_criteria (TIÊU CHÍ CHẤM KỸ NĂNG VIẾT 51..54) =====
// Content Manager thêm / sửa / xóa tại /content/writing-criteria (ContentWritingCriteriaController).
// AiGradingService đọc bảng này để dựng phần barem trong prompt gửi AI; trang luyện Viết và trang Đề thi hiển thị cho học viên.
// question_no: 51, 52, 53, 54 hoặc 0 = quy tắc chung cho câu 53 và 54.
// max_score: có giá trị = tiêu chí tính điểm (xuất hiện trong criteriaScores của AI); NULL = mục hướng dẫn / lưu ý không tính điểm.
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "writing_criteria", schema = "dbo") // ánh xạ tới bảng writing_criteria (ddl-auto=update tự tạo)
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class WritingCriterion { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "question_no", nullable = false) // cột question_no, bắt buộc
    private int questionNo; // câu áp dụng: 51..54, 0 = chung câu 53–54

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Việt / tiếng Hàn
    @Column(nullable = false, length = 200) // cột title, bắt buộc, tối đa 200 ký tự
    private String title; // tên tiêu chí (vd "Chỗ trống ㉠", "Sử dụng ngôn ngữ (x2)")

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Việt / tiếng Hàn
    @Column(nullable = false, length = 4000) // cột content, bắt buộc, tối đa 4000 ký tự
    private String content; // mô tả cách chấm / yêu cầu / thang mức (nhiều dòng)

    @Column(name = "max_score") // cột max_score, cho phép NULL
    private Integer maxScore; // điểm tối đa của tiêu chí; NULL = mục hướng dẫn không tính điểm

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    private int sortOrder; // thứ tự hiển thị trong cùng một câu (nhỏ trước)

    @Nationalized // lưu Unicode (NVARCHAR) cho tên người sửa
    @Column(name = "updated_by", length = 120) // cột updated_by, tối đa 120 ký tự
    private String updatedBy; // tên Content Manager sửa gần nhất (hệ thống nạp sẵn = "Hệ thống")

    @UpdateTimestamp // Hibernate tự gán khi tạo / sửa
    @Column(name = "updated_at") // cột updated_at
    private LocalDateTime updatedAt; // thời điểm sửa gần nhất

    // Là tiêu chí tính điểm (có điểm tối đa > 0)? Dùng ở template và AiGradingService
    public boolean isScored() {
        return maxScore != null && maxScore > 0; // có điểm tối đa dương
    }
}
