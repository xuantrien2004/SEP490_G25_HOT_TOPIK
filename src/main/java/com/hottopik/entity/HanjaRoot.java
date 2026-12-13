package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.*; // các class trong gói lombok
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// ===== HanjaRoot: BẢNG hanja_roots (GỐC HÁN TỰ) =====
// Quản lý ở HanjaServiceImpl (Content Manager); hiển thị ở trang Hán Hàn của học viên
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "hanja_roots", schema = "dbo") // ánh xạ tới bảng hanja_roots
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaRoot { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Integer id; // id (khoá chính)

    @Column(name = "hanja_char", length = 4, nullable = false, unique = true) // cột hanja_char, bắt buộc, tối đa 4 ký tự, không trùng
    private String hanjaChar; // ký tự Hán tự

    @Column(name = "sino_vi", length = 30, nullable = false) // cột sino_vi, bắt buộc, tối đa 30 ký tự
    private String sinoVi; // tiếng Việt Hán Việt

    @Column(name = "ko_reading", length = 10, nullable = false) // cột ko_reading, bắt buộc, tối đa 10 ký tự
    private String koReading; // đọc tiếng Hàn

    @Column(name = "meaning_vi", length = 200) // cột meaning_vi, tối đa 200 ký tự
    private String meaningVi; // nghĩa tiếng Việt

    @Column(name = "audio_url", length = 500) // cột audio_url, tối đa 500 ký tự
    private String audioUrl; // đường dẫn audio

    @Column(name = "sort_order", nullable = false) // cột sort_order, bắt buộc
    @Builder.Default // giá trị mặc định khi dùng builder
    private Short sortOrder = 0; // thứ tự hiển thị (mặc định 0)

    @Column(name = "status", length = 10, nullable = false) // cột status, bắt buộc, tối đa 10 ký tự
    @Builder.Default // giá trị mặc định khi dùng builder
    private String status = "DRAFT"; // trạng thái (mặc định "DRAFT")

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    @OneToMany(mappedBy = "hanjaRoot", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY) // quan hệ một-nhiều, tải lười (chỉ query khi dùng tới), phía ngược của trường hanjaRoot, lan truyền lưu / xoá, xoá phần tử bị gỡ
    @Builder.Default // giá trị mặc định khi dùng builder
    private List<HanjaRootWord> rootWords = new ArrayList<>(); // các từ vựng thuộc gốc Hán này
}
