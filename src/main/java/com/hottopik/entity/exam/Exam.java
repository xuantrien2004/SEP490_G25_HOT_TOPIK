package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

import jakarta.persistence.*; // các class trong gói jakarta.persistence
import lombok.Getter; // Lombok tạo getter
import lombok.NoArgsConstructor; // Lombok tạo constructor rỗng
import lombok.Setter; // Lombok tạo setter
import org.hibernate.annotations.CreationTimestamp; // tự gán ngày tạo
import org.hibernate.annotations.Nationalized; // cột Unicode (NVARCHAR)
import org.hibernate.annotations.UpdateTimestamp; // tự gán ngày sửa

import java.time.LocalDateTime; // ngày giờ
import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu List

// Full Mock hoặc Mini Test (Mini luôn có parent là một Full Mock đã phát hành).
// ===== Exam: BẢNG exams (ĐỀ THI THỬ) =====
// Soạn / xuất bản ở ExamComposerService (Content Manager); học viên làm qua LearnerExamService
@Entity // entity JPA: class này ánh xạ 1 bảng trong DB
@Table(name = "exams", schema = "dbo") // ánh xạ tới bảng exams
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
public class Exam { // khai báo entity

    @Id // khoá chính
    @GeneratedValue(strategy = GenerationType.IDENTITY) // id tự tăng do DB sinh (IDENTITY)
    private Long id; // id (khoá chính)

    @Column(unique = true, length = 20) // cấu hình cột, tối đa 20 ký tự, không trùng
    private String code; // mã

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(nullable = false, length = 200) // cấu hình cột, bắt buộc, tối đa 200 ký tự
    private String name; // tên

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private Track track; // track

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 10) // cấu hình cột, bắt buộc, tối đa 10 ký tự
    private ExamKind kind; // loại

    // Số thứ tự "Đề n" trong cặp (track, kind).
    @Column(name = "seq_no", nullable = false) // cột seq_no, bắt buộc
    private int seqNo; // số thứ tự

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "parent_exam_id") // khoá ngoại parent_exam_id
    private Exam parent; // cha

    @Column(name = "is_auto", nullable = false) // cột is_auto, bắt buộc
    private boolean auto; // tự động

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "source_id") // khoá ngoại source_id
    private ExamSource source; // nguồn

    @Enumerated(EnumType.STRING) // lưu enum dạng chuỗi (tên hằng)
    @Column(nullable = false, length = 20) // cấu hình cột, bắt buộc, tối đa 20 ký tự
    private ExamStatus status = ExamStatus.DRAFT; // trạng thái (mặc định ExamStatus.DRAFT)

    // PUBLISH hoặc ARCHIVE khi đang chờ duyệt.
    @Column(name = "pending_action", length = 10) // cột pending_action, tối đa 10 ký tự
    private String pendingAction; // thao tác đang chờ (luồng duyệt cũ)

    @Column(name = "approval_request_id") // cột approval_request_id
    private Long approvalRequestId; // id yêu cầu duyệt (luồng cũ)

    @Column(name = "listening_minutes", nullable = false) // cột listening_minutes, bắt buộc
    private int listeningMinutes; // thời gian phần Nghe (phút)

    @Column(name = "writing_minutes", nullable = false) // cột writing_minutes, bắt buộc
    private int writingMinutes; // thời gian phần Viết (phút)

    @Column(name = "reading_minutes", nullable = false) // cột reading_minutes, bắt buộc
    private int readingMinutes; // thời gian phần Đọc (phút)

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "writing_51_id") // khoá ngoại writing_51_id
    private WritingPrompt writing51; // câu Viết 51

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "writing_52_id") // khoá ngoại writing_52_id
    private WritingPrompt writing52; // câu Viết 52

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "writing_53_id") // khoá ngoại writing_53_id
    private WritingPrompt writing53; // câu Viết 53

    @ManyToOne(fetch = FetchType.LAZY) // quan hệ nhiều-một, tải lười (chỉ query khi dùng tới)
    @JoinColumn(name = "writing_54_id") // khoá ngoại writing_54_id
    private WritingPrompt writing54; // câu Viết 54

    @Nationalized // lưu Unicode (NVARCHAR) cho tiếng Hàn / Việt
    @Column(name = "created_by", length = 120) // cột created_by, tối đa 120 ký tự
    private String createdBy; // người tạo

    @Column(name = "published_at") // cột published_at
    private LocalDateTime publishedAt; // lúc xuất bản

    @CreationTimestamp // Hibernate tự gán thời điểm tạo
    @Column(name = "created_at", nullable = false, updatable = false) // cột created_at, bắt buộc, không cho sửa
    private LocalDateTime createdAt; // thời điểm tạo

    @UpdateTimestamp // Hibernate tự gán thời điểm sửa
    @Column(name = "updated_at", nullable = false) // cột updated_at, bắt buộc
    private LocalDateTime updatedAt; // thời điểm sửa

    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL, orphanRemoval = true) // quan hệ một-nhiều, phía ngược của trường exam, lan truyền lưu / xoá, xoá phần tử bị gỡ
    @OrderBy("section ASC, no ASC") // sắp câu theo phần, số câu
    private List<ExamItem> items = new ArrayList<>(); // các mục (mặc định new ArrayList<>())

    // ===== ĐỀ CÒN SỬA ĐƯỢC? =====
    public boolean isEditable() { // getter editable
        return status == ExamStatus.DRAFT; // chỉ đề nháp
    }

    // ===== DANH SÁCH CÂU VIẾT CỦA ĐỀ =====
    public List<WritingPrompt> writingPrompts() { // gọi từ LearnerExamService, ExamComposerService
        List<WritingPrompt> list = new ArrayList<>(); // danh sách
        if (writing51 != null) list.add(writing51); // thêm câu 51 nếu có
        if (writing52 != null) list.add(writing52); // câu 52
        if (writing53 != null) list.add(writing53); // câu 53
        if (writing54 != null) list.add(writing54); // câu 54
        return list; // trả list
    }

    // ===== ĐỦ 4 CÂU VIẾT? =====
    public boolean hasFullWritingSet() {
        return writing51 != null && writing52 != null && writing53 != null && writing54 != null; // cả 4 câu khác null
    }

    // ===== TỔNG THỜI GIAN LÀM BÀI (PHÚT) =====
    public int totalMinutes() {
        return switch (kind) { // theo loại đề
            case FULL -> listeningMinutes + readingMinutes + (track == Track.TOPIK_II ? writingMinutes : 0); // Full: Nghe + Đọc (+ Viết nếu TOPIK II)
            case LISTENING -> listeningMinutes; // Mini Nghe
            case READING -> readingMinutes; // Mini Đọc
            case WRITING -> writingMinutes; // Mini Viết
        };
    }

    // ===== TỔNG SỐ CÂU =====
    public int questionCount() {
        int writing = (kind == ExamKind.FULL || kind == ExamKind.WRITING) ? writingPrompts().size() : 0; // số câu Viết (đề Full / Mini Viết) → Exam.writingPrompts() dòng 120
        return items.size() + writing; // câu trắc nghiệm + câu Viết
    }
}
