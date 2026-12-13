package com.hottopik.dto; // gói com.hottopik.dto

import com.hottopik.entity.exam.Skill; // entity Skill
import com.hottopik.service.PracticeService; // service PracticeService
import com.hottopik.service.exam.ExamImportService; // service ExamImportService
import com.hottopik.service.exam.LearnerExamService; // service LearnerExamService
import java.util.List; // kiểu List
import java.util.Locale; // vùng ngôn ngữ

// Presentation adapter; form keys and submission endpoints stay with their existing flows.
// ===== QuestionPlayerItem: 1 CÂU HỎI CHO MÀN LÀM BÀI CHUNG =====
// Tạo qua practice() / exam() / preview(); dùng ở PracticeController, LearnerExamController, ContentExamController
public record QuestionPlayerItem(String key, Long id, int no, String skill, String label, // key, id, số câu, kỹ năng, nhãn
        String instruction, String prompt, String passage, String audio, String image, // hướng dẫn, đề bài, đoạn văn, audio, ảnh
        List<LearnerExamService.Choice> options, String selected, String checkUrl, // phương án, đã chọn, URL kiểm tra
        Integer answer, String explanation, String script, String groupKey) { // đáp án, giải thích, lời thoại, khoá nhóm

    public QuestionPlayerItem(String key, Long id, int no, String skill, String label, // constructor không có khoá nhóm
            String instruction, String prompt, String passage, String audio, String image, // các tham số
            List<LearnerExamService.Choice> options, String selected, String checkUrl, // tiếp
            Integer answer, String explanation, String script) { // tiếp
        this(key, id, no, skill, label, instruction, prompt, passage, audio, image, options, selected, checkUrl, answer, explanation, script, null); // gọi constructor đầy đủ với groupKey = null
    }

    // ===== KHOÁ NHÓM (GOM CÂU CHUNG ĐOẠN) =====
    public String resolveGroupKey() {
        if (groupKey != null && !groupKey.isBlank()) return groupKey; // có sẵn khoá nhóm
        if (audio != null && !audio.isBlank()) return audio; // theo audio
        if (passage != null && !passage.isBlank()) return "p_" + Math.abs(passage.trim().replaceAll("\\s+", " ").hashCode()); // theo băm đoạn văn
        if (image != null && !image.isBlank()) return image; // theo ảnh
        return "ng_" + key; // không có nhóm
    }

    // Adapter giao diện luyện dạng: giữ key answer_<questionId>, nhận diện phương án ảnh và cấp URL Kiểm tra; không nhúng đáp án ban đầu.
    // ===== TẠO CÂU CHO MÀN LUYỆN DẠNG =====
    public static QuestionPlayerItem practice(PracticeService.QuestionView q, Skill skill, // q = câu từ PracticeService, skill = kỹ năng
                                              String instruction, Long attemptId, String selected, String groupKey) { // hướng dẫn, id lượt, đã chọn, khoá nhóm
        return new QuestionPlayerItem("answer_" + q.id(), q.id(), q.no(), skill.name(), // key = "answer_" + id
                skill.getLabel(), instruction, q.prompt(), q.passage(), q.audio(), q.image(), // nhãn, hướng dẫn, nội dung, media
                q.options().stream().map(o -> choice(o, q.mediaBase())).toList(), selected, // phương án (đổi tên ảnh thành URL) → QuestionPlayerItem.choice() dòng 74
                "/practice/check/" + attemptId + "/" + q.id(), null, null, null, groupKey); // URL kiểm tra đáp án
    }

    // ===== TẠO CÂU CHO MÀN LUYỆN (RÚT GỌN) =====
    public static QuestionPlayerItem practice(PracticeService.QuestionView q, Skill skill, // q, skill
                                              String instruction, Long attemptId) { // hướng dẫn, id lượt
        return practice(q, skill, instruction, attemptId, null, null); // gọi bản đầy đủ → QuestionPlayerItem.practice() dòng 36
    }

    // Adapter đề thi giữ nguyên key q<ExamItem.id> và lựa chọn đã autosave; che tên file ở phương án ảnh, không thay logic chấm.
    // ===== TẠO CÂU CHO MÀN THI THỬ =====
    public static QuestionPlayerItem exam(LearnerExamService.QuestionView q, Long attemptId) { // q = câu từ LearnerExamService, attemptId
        return new QuestionPlayerItem(q.key(), q.id(), q.no(), q.skill().name(), q.skill().getLabel(), // key, id, số câu, kỹ năng
                q.instruction(), q.prompt(), q.passage(), q.audio(), q.image(), // nội dung, media
                q.options().stream().map(o -> new LearnerExamService.Choice(o.image() == null ? o.text() : null, o.image())).toList(), q.selected(), // phương án (chữ hoặc ảnh), đã chọn
                "/exam/attempt/" + attemptId + "/check/" + q.key(), null, null, null); // URL kiểm tra
    }

    // Bản xem như học viên lấy trực tiếp dữ liệu biên soạn, dùng key preview riêng; đáp án/lời giải có sẵn để kiểm tra tại chỗ, không tạo attempt.
    // ===== TẠO CÂU XEM TRƯỚC KHI IMPORT ĐỀ =====
    public static QuestionPlayerItem preview(ExamImportService.LearnerBai bai, // bai = nhóm câu, ask = câu hỏi
                                            ExamImportService.LearnerAsk ask, Long sourceId, int index) { // sourceId, index
        String base = "/content/media/" + sourceId + "/"; // URL media của nguồn đề
        Integer answer = ask.answer() != null && ask.answer().matches("[1-4]") ? Integer.valueOf(ask.answer()) : null; // đáp án 1..4
        String img = (ask.image() != null && !ask.image().isBlank()) ? ask.image() : bai.image(); // ảnh câu, không có thì ảnh nhóm
        return new QuestionPlayerItem("preview_" + index, null, ask.no(), bai.skill().name(), // key preview
                bai.skill().getLabel(), bai.instructionKo(), ask.prompt(), bai.passage(), // nội dung
                media(base, bai.audio()), media(base, img), // URL audio, ảnh → QuestionPlayerItem.media() dòng 80
                java.util.Arrays.asList(ask.opt1(), ask.opt2(), ask.opt3(), ask.opt4()).stream().map(o -> choice(o, base)).toList(), // 4 phương án → QuestionPlayerItem.choice() dòng 74
                null, null, answer, ask.explanation(), bai.script()); // đáp án, giải thích, lời thoại
    }

    // Hàm phụ: phương án chữ hoặc ảnh
    private static LearnerExamService.Choice choice(String text, String base) {
        boolean image = text != null && text.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|gif|webp)$"); // là tên file ảnh?
        return new LearnerExamService.Choice(image ? null : text, image ? media(base, text) : null); // ảnh -> URL, chữ -> giữ nguyên → QuestionPlayerItem.media() dòng 80
    }

    // Hàm phụ: ghép URL media (encode tên file)
    private static String media(String base, String filename) {
        return base == null || filename == null || filename.isBlank() ? null : base // thiếu -> null
                + org.springframework.web.util.UriUtils.encodePathSegment(filename, java.nio.charset.StandardCharsets.UTF_8); // encode tên file
    }
}
