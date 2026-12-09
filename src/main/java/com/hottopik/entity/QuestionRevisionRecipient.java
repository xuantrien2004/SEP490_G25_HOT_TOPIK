package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)

// ===== QuestionRevisionRecipient: HỌC VIÊN BỊ ẢNH HƯỞNG BỞI 1 LẦN SỬA CÂU =====
// Ghi ở QuestionCorrectionService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name="question_revision_recipients", schema="dbo", uniqueConstraints=@UniqueConstraint(columnNames={"revision_id","user_id"})) // ánh xạ tới bảng question_revision_recipients (có ràng buộc không trùng)
@Getter @Setter // Lombok tạo getter / setter
public class QuestionRevisionRecipient { // khai báo entity
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; // khoá chính tự tăng
    @Column(name="revision_id",nullable=false) private Long revisionId; // id lần sửa
    @Column(name="user_id",nullable=false) private Long userId; // id học viên
    @Nationalized @Column(columnDefinition="nvarchar(max)") private String adjustmentsJson; // điều chỉnh điểm (JSON)
}
