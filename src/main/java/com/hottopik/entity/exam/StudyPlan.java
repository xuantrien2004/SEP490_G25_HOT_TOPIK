package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo

import java.time.LocalDate; // ngày
import java.time.LocalDateTime; // ngày giờ

// Lộ trình một học viên đã tạo từ một bản phát hành.
// Bản Content Manager đổi sau đó không xếp lại lịch này.
// ===== StudyPlan: BẢNG study_plans (KẾ HOẠCH HỌC CỦA HỌC VIÊN) =====
// Dùng ở LearnerRoadmapService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "study_plans", schema = "dbo", // ánh xạ tới bảng study_plans
        uniqueConstraints = @UniqueConstraint(name = "uq_study_plans_owner", columnNames = "owner_email")) // mỗi học viên 1 kế hoạch
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class StudyPlan { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(name = "owner_email", nullable = false, length = 180) // cột owner_email, bắt buộc, tối đa 180 ký tự
    private String ownerEmail; // email chủ sở hữu

    @Column(name = "program_id", nullable = false) // cột program_id, bắt buộc
    private Long programId; // id lộ trình

    @Column(name = "version_code", nullable = false, length = 20) // cột version_code, bắt buộc, tối đa 20 ký tự
    private String versionCode; // mã phiên bản

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Column(name = "total_days", nullable = false) // cột total_days, bắt buộc
    private int totalDays; // số ngày tổng

    @Column(name = "items_per_day", nullable = false) // cột items_per_day, bắt buộc
    private int itemsPerDay; // số mục mỗi ngày

    @Column(name = "minutes_per_day", nullable = false) // cột minutes_per_day, bắt buộc
    private int minutesPerDay; // số phút mỗi ngày

    @Column(name = "start_date", nullable = false) // cột start_date, bắt buộc
    private LocalDate startDate; // ngày bắt đầu

    // Các ô đã học, dạng {@code 11:0,11:1}.
    @Lob // dữ liệu lớn (NVARCHAR(MAX) / CLOB)
    @Column(name = "done_keys") // cột done_keys
    private String doneKeys; // các mục đã hoàn thành

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo
}
