package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.entity.exam.*; // Entity khuôn câu, enum Track/Skill/ResourceScope/TemplateStatus...
import com.hottopik.repository.exam.QuestionTemplateRepository; // Repository khuôn
import org.springframework.stereotype.Service; // Spring Bean
import org.springframework.transaction.annotation.Transactional; // Transaction

import java.util.ArrayList; // Danh sách động
import java.util.List; // List

// Lớp QuestionTemplateService: đọc và sửa khuôn câu hỏi (dạng câu). Gọi từ các controller Content (ngân hàng câu, nhập đề).
@Service // Spring Bean
public class QuestionTemplateService {

    private final QuestionTemplateRepository templates; // Repository khuôn

    // Constructor: Spring tiêm repository
    // [Luồng] Constructor: Spring tự tạo bean QuestionTemplateService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public QuestionTemplateService(QuestionTemplateRepository templates) {
        this.templates = templates; // Gán
    }

    // ===== DANH SÁCH KHUÔN (lọc theo track/kỹ năng, null = không lọc) =====
    // [Luồng] Gọi từ: ContentExamController.questionTypes() dòng 180, ContentExamController.templates() dòng 211, ContentExamController.questions() dòng 1728, 1733, ContentExamController.fillManualEntry() dòng 2032, ContentPortalController.dashboard() dòng 172
    public List<QuestionTemplate> list(Track track, Skill skill) {
        if (track != null && skill != null) return templates.findByTrackAndSkillOrderByCodeAsc(track, skill); // Có cả 2 điều kiện -> truy vấn thẳng → QuestionTemplateRepository.findByTrackAndSkillOrderByCodeAsc() dòng 22
        return templates.findAllByOrderByCodeAsc().stream() // Lấy tất cả theo mã → QuestionTemplateRepository.findAllByOrderByCodeAsc() dòng 19
                .filter(t -> track == null || t.getTrack() == track) // Lọc track
                .filter(t -> skill == null || t.getSkill() == skill) // Lọc kỹ năng
                .toList();
    }

    // ===== LẤY 1 KHUÔN THEO MÃ =====
    // [Luồng] Gọi từ: QuestionTemplateService.update() dòng 83, ContentExamController.templateDetail() dòng 272
    public QuestionTemplate get(String code) {
        return templates.findByCode(code).orElseThrow(() -> new ExamDomainException("Không có dạng câu " + code + ".")); // Không có -> ExamDomainException → QuestionTemplateRepository.findByCode() dòng 16
    }

    // Các ô form nhập câu phải hiện khi admin chọn khuôn này (danh sách dòng mô tả hiển thị trên form).
    // [Luồng] Gọi từ: ContentExamController.templateDetail() dòng 283
    public List<String> fields(QuestionTemplate t) {
        List<String> lines = new ArrayList<>(); // Danh sách dòng
        lines.add("Đề dẫn của dạng lấy từ hướng dẫn chuẩn, hiện một lần khi sang dạng mới."); // Dòng đề dẫn
        if (t.isPromptRequired()) lines.add("Câu hỏi hoặc đề bài: bắt buộc, riêng từng câu."); // Câu hỏi bắt buộc
        resource(lines, "File nghe", t.getAudioScope(), t.isAudioRequired()); // Hàm phụ resource(): mô tả file nghe → QuestionTemplateService.resource() dòng 72
        resource(lines, "Ảnh hoặc biểu đồ", t.getImageScope(), t.isImageRequired()); // Mô tả ảnh → QuestionTemplateService.resource() dòng 72
        resource(lines, "Đoạn văn", t.getPassageScope(), t.isPassageRequired()); // Mô tả đoạn văn → QuestionTemplateService.resource() dòng 72
        resource(lines, "Phụ đề", t.getScriptScope(), false); // Mô tả phụ đề → QuestionTemplateService.resource() dòng 72
        if (t.getScriptScope() == ResourceScope.GROUP) { // Phụ đề thuộc nhóm
            lines.add("Phụ đề thuộc nhóm, giấu khi đang làm bài, chỉ mở trong phần giải thích."); // gọi lines.add()
        }
        if (t.getOptionCount() != null) { // Có lựa chọn
            lines.add(t.getOptionCount() + " lựa chọn. Đáp án là một phương án, kiểu " + t.getAnswerType().getLabel() + "."); // gọi lines.add()
        } else { // Không có lựa chọn
            lines.add("Không có bốn lựa chọn A/B/C/D. Đáp án kiểu " + t.getAnswerType().getLabel() + "."); // gọi lines.add()
        }
        if (t.allowsSeveralChildren()) { // Nhiều câu con → QuestionTemplate.allowsSeveralChildren() dòng 162
            lines.add("Một bài có " + t.childLabel() + ". File nghe hoặc đoạn văn lưu một lần ở nhóm. Mỗi câu con vẫn tính là một câu."); // gọi lines.add() → QuestionTemplate.childLabel() dòng 167
        } else { // Câu độc lập
            lines.add("Câu độc lập: nhóm chỉ có 1 câu, không cần schema nhóm riêng."); // gọi lines.add()
        }
        if (t.getMinChars() != null || t.getMaxChars() != null) { // Có giới hạn độ dài
            lines.add("Độ dài bài viết " + t.getMinChars() + "–" + t.getMaxChars() + " chữ, theo hướng dẫn đề chuẩn."); // gọi lines.add()
        }
        lines.add("Điểm trong một đề gắn ở vị trí câu. Dạng câu không ghi đè điểm đó."); // Ghi chú điểm
        lines.add("Chấm: " + t.getGrading().getLabel() + "."); // Cách chấm
        return lines; // Trả danh sách
    }

    // Hàm phụ: thêm dòng mô tả 1 loại tài nguyên (bỏ qua nếu phạm vi NONE)
    // [Luồng] Gọi từ: QuestionTemplateService.fields() dòng 45, 46, 47 …
    private static void resource(List<String> lines, String label, ResourceScope scope, boolean required) {
        if (scope == ResourceScope.NONE) return; // Không dùng
        lines.add(label + ": " + scope.getLabel() + (required ? ", bắt buộc." : ", thêm khi bài có.")); // Thêm dòng
    }

    // ===== CẬP NHẬT KHUÔN ===== Chỉ Content Manager; đổi tên, mô tả, trạng thái, phạm vi dùng; tăng phiên bản
    // [Luồng] Gọi từ: ContentExamController.updateTemplate() dòng 307
    @Transactional // Transaction (JPA tự lưu thay đổi khi commit)
    public void update(String code, String name, String description, TemplateStatus status,
                       boolean allowMiniTest, boolean allowPractice, boolean allowRoadmap, Actor actor) { // allowMiniTest = allow Mini đề; allowPractice = allow luyện tập; allowRoadmap = allow lộ trình; actor = người thực hiện
        if (!actor.isContentManager()) throw new ExamDomainException("Chỉ Content Manager được sửa dạng câu."); // Không phải Content Manager -> lỗi → Actor.isContentManager() dòng 26
        QuestionTemplate t = get(code); // Lấy khuôn → QuestionTemplateService.get() dòng 35
        String nextName = name == null ? "" : name.trim(); // Tên mới
        if (nextName.length() < 3 || nextName.length() > 200) { // Tên 3-200 ký tự
            throw new ExamDomainException("Tên dạng câu dài từ 3 đến 200 ký tự."); // báo lỗi: Tên dạng câu dài từ 3 đến 200 ký tự.
        }
        String nextDescription = description == null ? "" : description.trim(); // Mô tả mới
        if (nextDescription.length() < 5) throw new ExamDomainException("Mô tả dạng câu cần ít nhất 5 ký tự."); // Mô tả tối thiểu 5 ký tự
        if (status == null) throw new ExamDomainException("Chọn trạng thái dạng câu."); // Bắt buộc trạng thái
        t.setName(nextName); // Gán tên
        t.setDescription(nextDescription); // Gán mô tả
        t.setStatus(status); // Gán trạng thái
        t.setAllowMiniTest(allowMiniTest); // Cho đề mini
        t.setAllowPractice(allowPractice); // Cho luyện tập
        t.setAllowRoadmap(allowRoadmap); // Cho lộ trình
        t.setCustomized(true); // Đánh dấu đã sửa tay (seeder không ghi đè)
        t.setVersion(t.getVersion() + 1); // Tăng phiên bản
        t.setUpdatedBy(actor.name()); // Người cập nhật
    }
}
