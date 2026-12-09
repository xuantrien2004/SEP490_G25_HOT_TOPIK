package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import java.time.LocalDateTime; // ngày giờ

// ===== QuestionRevision: BẢNG LỊCH SỬ SỬA CÂU HỎI TỪ BÁO LỖI =====
// Ghi ở QuestionCorrectionService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name="question_revisions", schema="dbo") // ánh xạ tới bảng question_revisions
@Getter @Setter // Lombok tạo getter / setter
public class QuestionRevision { // khai báo entity
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) // khoá chính tự tăng
    private Long id; // id (khoá chính)
    private Long questionId; // id câu hỏi
    private Long reportId; // id báo lỗi
    @Column(length=10) private String kind; // loại câu (MCQ / WRITING)
    @Column(length=30) private String correctionType; // kiểu sửa (đáp án, nội dung...)
    @Column(length=30) private String scorePolicy; // chính sách chấm lại điểm
    @Nationalized @Column(columnDefinition="nvarchar(max)") private String beforeJson; // dữ liệu câu trước khi sửa (JSON)
    @Nationalized @Column(columnDefinition="nvarchar(max)") private String afterJson; // dữ liệu câu sau khi sửa (JSON)
    @Nationalized @Column(length=2000) private String note; // ghi chú
    private LocalDateTime createdAt = LocalDateTime.now(); // thời điểm tạo (mặc định LocalDateTime.now())
}
