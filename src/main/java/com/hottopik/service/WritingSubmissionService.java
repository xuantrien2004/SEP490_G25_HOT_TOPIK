package com.hottopik.service; // Gói service: chứa lớp nghiệp vụ (business logic) của hệ thống

import com.fasterxml.jackson.databind.ObjectMapper; // Jackson: chuyển DTO <-> chuỗi JSON (cột payload trong bảng bài viết)
import com.hottopik.dto.UserDTO; // DTO người dùng đang đăng nhập (lấy từ session qua AuthHelper ở controller)
import com.hottopik.dto.WritingSubmissionDTO; // DTO bài viết: toàn bộ dữ liệu bài nộp được lưu dạng JSON trong payload
import com.hottopik.dto.WritingSubmissionDTO.CriterionScore; // Lớp con: điểm từng tiêu chí (chỗ trống ㉠/㉡ của câu 51-52)
import com.hottopik.entity.WritingSubmission; // Entity bảng bài viết (id, learnerId, mentorId, status, payload...)
import com.hottopik.entity.UserNotification; // Entity thông báo gửi cho học viên
import com.hottopik.entity.exam.WritingPrompt; // Entity đề Viết (câu 51-54, đề bài, đáp án mẫu, biểu đồ)
import com.hottopik.repository.WritingSubmissionRepository; // Repository truy vấn bảng bài viết
import com.hottopik.repository.UserNotificationRepository; // Repository lưu thông báo
import com.hottopik.repository.exam.WritingPromptRepository; // Repository truy vấn đề Viết
import com.hottopik.entity.exam.QuestionStatus; // Enum trạng thái đề (ACTIVE/...)
import lombok.RequiredArgsConstructor; // Lombok (import còn để lại, lớp này tự viết constructor)
import org.springframework.stereotype.Service; // Đánh dấu Spring Bean tầng service
import org.springframework.transaction.annotation.Transactional; // Quản lý transaction DB
import org.springframework.http.HttpStatus; // Mã HTTP (403, 404, 401...)
import org.springframework.web.server.ResponseStatusException; // Ném lỗi kèm mã HTTP về controller
import java.time.LocalDateTime; // Thời điểm hiện tại (ngày nộp, ngày chấm)
import java.time.format.DateTimeFormatter; // Định dạng ngày giờ thành chuỗi
import java.util.*; // List, Map, Optional, Objects, Set, Comparator...

// Lớp WritingSubmissionService: xử lý toàn bộ vòng đời bài Viết TOPIK (câu 51-54):
// học viên nộp bài / lưu nháp -> AI chấm (AiGradingService) -> gửi Giáo viên (VIP) -> GV nhận, chấm hoặc từ chối
// -> học viên khiếu nại / hỏi / đánh giá -> GV xử lý khiếu nại / trả lời.
// Được gọi từ WritingController, LearnerExamController (phần Viết trong đề thi), MentorController (GV chấm).
@Service // Spring tạo 1 bean duy nhất của lớp này
@Transactional // Mọi method public chạy trong transaction
public class WritingSubmissionService {
    private final WritingSubmissionRepository submissions; // Truy cập bảng bài viết
    private final WritingPromptRepository prompts; // Truy cập bảng đề Viết
    private final com.hottopik.repository.UserRepository users; // Truy cập bảng tài khoản (kiểm tra người nộp có thật)
    private final UserNotificationRepository notifications; // Lưu thông báo cho học viên
    private final ObjectMapper json; // Đọc/ghi payload JSON
    private final com.hottopik.service.ai.AiGradingService aiGradingService; // Dịch vụ chấm AI (có thể null nếu không cấu hình)
    private final com.hottopik.service.LearnerQuotaService quotaService; // Dịch vụ hạn mức lượt AI / lượt gửi GV (có thể null)
    @org.springframework.beans.factory.annotation.Autowired(required = false) // Tiêm nếu có bean CoinService, không có thì để null
    private CoinService coinService; // Dịch vụ cộng xu thưởng khi luyện viết
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // Định dạng ngày giờ lưu trong payload

    // ===== CONSTRUCTOR CHÍNH (Spring dùng) =====
    // [Luồng] Constructor: Spring tự tạo bean WritingSubmissionService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @org.springframework.beans.factory.annotation.Autowired // Spring dùng constructor này để tiêm phụ thuộc
    public WritingSubmissionService(WritingSubmissionRepository submissions,
                                    WritingPromptRepository prompts, // prompts = prompts
                                    com.hottopik.repository.UserRepository users, // users = người dùng
                                    UserNotificationRepository notifications, // notifications = thông báo
                                    ObjectMapper json, // json = (JSON)
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) com.hottopik.service.ai.AiGradingService aiGradingService, // Không bắt buộc
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) com.hottopik.service.LearnerQuotaService quotaService) { // Không bắt buộc
        this.submissions = submissions; // Gán repository bài viết
        this.prompts = prompts; // Gán repository đề Viết
        this.users = users; // Gán repository người dùng
        this.notifications = notifications; // Gán repository thông báo
        this.json = json; // Gán ObjectMapper
        this.aiGradingService = aiGradingService; // Gán dịch vụ AI (có thể null)
        this.quotaService = quotaService; // Gán dịch vụ hạn mức (có thể null)
    }

    // ===== CONSTRUCTOR PHỤ (dùng trong test, không có AI/hạn mức) =====
    // [Luồng] Constructor: Spring tự tạo bean WritingSubmissionService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public WritingSubmissionService(WritingSubmissionRepository submissions,
                                    WritingPromptRepository prompts, // prompts = prompts
                                    com.hottopik.repository.UserRepository users, // users = người dùng
                                    UserNotificationRepository notifications, // notifications = thông báo
                                    ObjectMapper json) { // json = (JSON)
        this(submissions, prompts, users, notifications, json, null, null); // Gọi constructor chính với AI và quota = null
    }

    // ===== LẤY TẤT CẢ BÀI ĐÃ GỬI GV =====
    // Gọi từ MentorController (danh sách bài cho Giáo viên). Bỏ các bài chỉ chấm AI ("submitted").
    @Transactional(readOnly = true) // Chỉ đọc
    public List<WritingSubmissionDTO> getAllSubmissions() {
        return submissions.findAll().stream().map(this::decode).filter(s -> !"submitted".equals(s.getStatus())).toList(); // Đọc tất cả -> decode payload -> lọc bỏ "submitted" → WritingSubmissionService.decode() dòng 742
    }
    // ===== LẤY BÀI CỦA 1 HỌC VIÊN (mới nhất trước) =====
    // Gọi từ WritingController (lịch sử bài viết) và các hàm nội bộ examSubmissions/sentToTeacherByPrompt.
    @Transactional(readOnly = true)
    public List<WritingSubmissionDTO> getSubmissionsByLearner(Long userId) { // hàm getSubmissionsByLearner: lấy Submissions theo học viên (trả List<WritingSubmissionDTO>)
        return submissions.findByLearnerId(userId).stream().map(this::decode) // Lấy bài theo learnerId rồi decode JSON → WritingSubmissionRepository.findByLearnerId() dòng 16 → WritingSubmissionService.decode() dòng 742
                .sorted(Comparator.comparing((WritingSubmissionDTO s) -> LocalDateTime.parse(s.getSubmittedAt(), FMT)).reversed()).toList(); // Sắp theo ngày nộp giảm dần
    }
    // ===== LẤY BÀI LUYỆN TẬP CHỈ CHẤM AI =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<WritingSubmissionDTO> getPracticeSubmissionsByLearner(Long userId) { // hàm getPracticeSubmissionsByLearner: lấy luyện tập Submissions theo học viên (trả List<WritingSubmissionDTO>)
        return getSubmissionsByLearner(userId).stream() // Gọi hàm trên lấy toàn bộ bài của học viên → WritingSubmissionService.getSubmissionsByLearner() dòng 79
                .filter(s -> "submitted".equalsIgnoreCase(s.getStatus())).toList(); // Chỉ giữ bài trạng thái "submitted"
    }
    // ===== LẤY 1 BÀI THEO ID =====
    // [Luồng] Gọi từ: WritingSubmissionService.owned() dòng 100, TeacherPortalController.dashboard() dòng 115, 134, TeacherPortalController.grade() dòng 268, TeacherPortalController.saveDraft() dòng 329, WritingController.submissionChart() dòng 377, WritingController.regradeAi() dòng 473
    @Transactional(readOnly = true)
    public Optional<WritingSubmissionDTO> getById(String id) { // hàm getById: lấy theo id (trả Optional<WritingSubmissionDTO>)
        Long key = submissionKey(id); // Hàm phụ submissionKey(): chuyển chuỗi id -> Long (null nếu sai định dạng) → WritingSubmissionService.submissionKey() dòng 729
        return key == null ? Optional.empty() : submissions.findById(key).map(this::decode); // Tìm trong DB rồi decode → WritingSubmissionService.decode() dòng 742
    }
    // ===== LẤY BÀI VÀ KIỂM TRA CHỦ SỞ HỮU =====
    // Gọi từ WritingController khi học viên xem bài của mình.
    public WritingSubmissionDTO owned(String id, Long learnerId) {
        WritingSubmissionDTO s = getById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)); // Không có bài -> HTTP 404 → WritingSubmissionService.getById() dòng 93
        if (!Objects.equals(s.getLearnerId(), learnerId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND); // Không phải bài của mình -> HTTP 404 (giấu sự tồn tại)
        return s; // Trả bài về controller
    }
    // ===== NỘP BÀI LUYỆN TẬP =====
    // Gọi từ WritingController khi học viên nộp bài luyện tập (teacher=true là gửi GV, false là chấm AI).
    public WritingSubmissionDTO submit(UserDTO user, Long promptId, String answer, boolean teacher) {
        return submit(user, promptId, answer, teacher, null, null); // Gọi hàm submit private với attemptId=null, title=null (luyện tập) → WritingSubmissionService.submit() dòng 252
    }
    // ===== GỬI GIÁO VIÊN CHẤM CÂU VIẾT TRONG ĐỀ THI =====
    // Caller khóa và xác minh lượt thi; chỉ nhận nội dung đã lưu của chính lượt đó.
    // Gọi từ LearnerExamController khi học viên bấm "Gửi Giáo viên chấm" ở trang kết quả đề thi.
    public WritingSubmissionDTO submitExam(UserDTO user, Long promptId, String answer, Long attemptId, String title) {
        if (!user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gửi Giáo viên chấm là quyền lợi VIP."); // Không phải VIP -> HTTP 403
        if (quotaService != null) { // Nếu có dịch vụ hạn mức
            var teacherQuota = quotaService.getTeacherReviewQuota(user); // Gọi LearnerQuotaService.getTeacherReviewQuota() dòng 241: còn lượt gửi GV không
            if (!teacherQuota.canSubmit()) throw new IllegalArgumentException(teacherQuota.message()); // Hết lượt -> báo lỗi kèm thông điệp
        }
        WritingPrompt p = prompts.findById(promptId).orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng.")); // Lấy đề Viết
        WritingSubmissionDTO thisAttemptSub = examSubmissions(user.getId(), attemptId).get(promptId); // Bài của câu này trong chính lượt thi này (có thể null) → WritingSubmissionService.examSubmissions() dòng 227
        String reason = examSendBlockReason(thisAttemptSub, // Kiểm tra quy tắc gửi GV (hàm static bên dưới) → WritingSubmissionService.examSendBlockReason() dòng 201
                sentToTeacherByPrompt(user.getId()).get(promptId), p.getNo(), answer); // Bài cùng đề đã gửi GV ở bất kỳ lượt nào → WritingSubmissionService.sentToTeacherByPrompt() dòng 236
        if (reason != null) throw new IllegalArgumentException(reason); // Bị chặn -> báo lý do
        // Nếu bài trong lượt thi đã có (ví dụ đã chấm AI ở trạng thái "submitted"), chỉ cần chuyển sang "waiting" cho Giáo viên
        if (thisAttemptSub != null && "submitted".equalsIgnoreCase(thisAttemptSub.getStatus())
                && (thisAttemptSub.getRejectReason() == null || thisAttemptSub.getRejectReason().isBlank())) { // Đã chấm AI, chưa bị từ chối
            WritingSubmission e = locked(thisAttemptSub.getId()); // Khóa dòng DB (SELECT ... FOR UPDATE) → WritingSubmissionService.locked() dòng 735
            WritingSubmissionDTO s = decode(e); // Đọc payload → WritingSubmissionService.decode() dòng 742
            s.setStatus("waiting"); // Chuyển sang chờ GV nhận
            s.setDueDeadline("Đang chờ Giáo viên nhận chấm"); // Nhãn hiển thị
            save(e, s); // Lưu lại DB → WritingSubmissionService.save() dòng 748
            return s; // Trả về controller
        }
        return submit(user, promptId, answer, true, attemptId, title); // Chưa có bài -> tạo bài mới gửi GV (teacher=true) → WritingSubmissionService.submit() dòng 252
    }

    // ===== NỘP ĐỀ THI: GỬI GIÁO VIÊN CHẤM NGAY (KHÔNG ĐƯỢC THÌ AI CHẤM) =====
    // Gọi từ LearnerExamService khi nộp bài có phần Viết. Câu để trống / đề không còn ACTIVE -> không gửi, trả null.
    // VIP còn lượt gửi GV và câu chưa từng gửi GV -> gửi Giáo viên; ngược lại (Free, hết lượt, đã gửi ở lượt khác) -> AI chấm như trước.
    // Kiểm tra trước mọi điều kiện để không ném lỗi giữa transaction nộp bài.
    public WritingSubmissionDTO submitExamToTeacherOrAi(UserDTO user, Long promptId, String answer, Long attemptId, String title) {
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE).orElse(null); // đề Viết đang ACTIVE
        if (p == null || !hasAnswer(p.getNo(), answer) || answer.length() > 6000) return null; // không còn đề / để trống / quá dài -> không gửi → WritingSubmissionService.hasAnswer() dòng 378
        boolean teacherOk = user.isVip() // chỉ VIP được gửi Giáo viên
                && (quotaService == null || quotaService.getTeacherReviewQuota(user).canSubmit()) // còn lượt gửi GV → LearnerQuotaService.getTeacherReviewQuota() dòng 241
                && examSendBlockReason(examSubmissions(user.getId(), attemptId).get(promptId), // không bị chặn theo quy tắc gửi GV → WritingSubmissionService.examSendBlockReason() dòng 201 → WritingSubmissionService.examSubmissions() dòng 227
                        sentToTeacherByPrompt(user.getId()).get(promptId), p.getNo(), answer) == null; // → WritingSubmissionService.sentToTeacherByPrompt() dòng 236
        return teacherOk ? submitExam(user, promptId, answer, attemptId, title) // gửi Giáo viên chấm → WritingSubmissionService.submitExam() dòng 112
                : submitExamWithAi(user, promptId, answer, attemptId, title); // không gửi được -> AI chấm → WritingSubmissionService.submitExamWithAi() dòng 153
    }

    // ===== CHẤM AI CÂU VIẾT TRONG ĐỀ THI =====
    // Gọi từ LearnerExamController/ExamAttemptService khi nộp đề thi: chấm AI cho từng câu Viết có nội dung.
    public WritingSubmissionDTO submitExamWithAi(UserDTO user, Long promptId, String answer, Long attemptId, String title) {
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE) // Lấy đề Viết đang ACTIVE
                .orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng.")); // Không có -> lỗi
        if (!hasAnswer(p.getNo(), answer)) { // Bài trống → WritingSubmissionService.hasAnswer() dòng 378
            return null; // Không chấm, trả null
        }
        WritingSubmissionDTO thisAttemptSub = examSubmissions(user.getId(), attemptId).get(promptId); // Bài đã có trong lượt thi này? → WritingSubmissionService.examSubmissions() dòng 227
        if (thisAttemptSub != null) { // Đã có bài -> chỉ chấm AI nếu chưa có điểm AI
            WritingSubmission e = locked(thisAttemptSub.getId()); // Khóa dòng DB → WritingSubmissionService.locked() dòng 735
            WritingSubmissionDTO s = decode(e); // Đọc payload → WritingSubmissionService.decode() dòng 742
            if (aiGradingService != null && s.getAiScore() == null) { // Có dịch vụ AI và chưa chấm
                boolean canGrade = true; // Mặc định cho chấm
                if (quotaService != null) { // nếu quotaService có giá trị
                    var aiQuota = quotaService.getAiWritingQuota(user, p.getNo()); // Gọi LearnerQuotaService.getAiWritingQuota() dòng 187: còn lượt AI không
                    canGrade = aiQuota.canGrade(); // Cập nhật cờ
                }
                if (canGrade) { // nếu canGrade
                    try { // bắt lỗi cho khối lệnh bên dưới
                        aiGradingService.gradeSubmission(s, p); // Gọi AiGradingService.gradeSubmission() dòng 48: ghi điểm/nhận xét AI vào s
                        if (quotaService != null) quotaService.consumeAiWritingQuota(user); // Trừ 1 lượt AI → LearnerQuotaService.consumeAiWritingQuota() dòng 223
                        save(e, s); // Lưu kết quả chấm → WritingSubmissionService.save() dòng 748
                    } catch (Exception ignored) {} // Lỗi AI -> bỏ qua, không làm hỏng việc nộp đề
                }
            }
            return s; // Trả bài
        }
        return submit(user, promptId, answer, false, attemptId, title); // Chưa có -> tạo bài mới và chấm AI (teacher=false) → WritingSubmissionService.submit() dòng 252
    }

    // ===== LƯU KẾT QUẢ BÀI VIẾT CỦA LƯỢT THI ĐÃ CÓ ĐIỂM =====
    // Gọi từ FullMockHistorySeeder: ghi bài Viết kèm điểm/nhận xét vào writing_submissions qua cùng hàm save() của hệ thống
    public WritingSubmissionDTO recordExamResult(WritingSubmissionDTO s) {
        save(new WritingSubmission(), s); // INSERT dòng mới + payload JSON → WritingSubmissionService.save() dòng 748
        return s; // trả bài đã có id
    }

    // Gọi từ FullMockHistorySeeder: xoá bài Viết của lượt thi mẫu khi thay dữ liệu mẫu bản mới
    public void deleteSeeded(String id) {
        Long key = submissionKey(id); // id dạng Long → WritingSubmissionService.submissionKey() dòng 729
        if (key != null) submissions.deleteById(key); // DELETE theo id
    }

    // ===== QUY TẮC GỬI GV CHO CÂU VIẾT TRONG ĐỀ THI =====
    // Trả về lý do bị chặn, hoặc null nếu được gửi.
    // - Bài của chính lượt này đã bị từ chối: phải làm lại đề (lượt mới) mới được gửi lại.
    // - Bài đã chấm AI ("submitted", chưa bị từ chối): ĐƯỢC PHÉP gửi Giáo viên chấm tiếp.
    // - Câu đã gửi/đang chấm/đã chấm (ở bất kỳ lượt nào): không được gửi nữa.
    // Gọi từ submitExam() ở trên và từ LearnerExamController (ẩn/hiện nút gửi GV).
    public static String examSendBlockReason(WritingSubmissionDTO thisAttempt, WritingSubmissionDTO sentAny, int no, String answer) {
        if (isRejectedExamSubmission(thisAttempt)) // Bài lượt này đã bị GV từ chối → WritingSubmissionService.isRejectedExamSubmission() dòng 220
            return "Giáo viên đã từ chối chấm câu này. Hãy làm lại đề để gửi lại Giáo viên chấm.";
        if (thisAttempt != null && "submitted".equalsIgnoreCase(thisAttempt.getStatus()) // nếu thisAttempt có giá trị và "submitted".equalsIgnoreCase(thisAttempt.ge…
                && (thisAttempt.getRejectReason() == null || thisAttempt.getRejectReason().isBlank())) { // Đã chấm AI, chưa bị từ chối
            if (!hasAnswer(no, answer)) return "Câu này chưa có nội dung nên không thể gửi Giáo viên chấm."; // Trống -> chặn → WritingSubmissionService.hasAnswer() dòng 378
            return null; // Cho phép gửi Giáo viên sau khi AI đã chấm!
        }
        WritingSubmissionDTO sent = thisAttempt != null ? thisAttempt : sentAny; // Ưu tiên bài lượt này, không có thì bài đã gửi ở lượt khác
        if (sent != null) // Đã gửi rồi
            return "graded".equalsIgnoreCase(sent.getStatus()) ? "Câu này đã được Giáo viên chấm, không thể gửi lại." // Đã chấm
                    : "Câu này đã được gửi Giáo viên chấm."; // Đang chờ/đang chấm
        if (!hasAnswer(no, answer)) return "Câu này chưa có nội dung nên không thể gửi Giáo viên chấm."; // Trống -> chặn → WritingSubmissionService.hasAnswer() dòng 378
        return null; // Được gửi
    }

    // ===== BÀI ĐỀ THI ĐÃ BỊ GV TỪ CHỐI? =====
    // Bài đề thi chỉ ở trạng thái "submitted" sau khi GV từ chối (kể cả bản ghi cũ không lưu rejectReason).
    // [Luồng] Gọi từ: WritingSubmissionService.examSendBlockReason() dòng 202, WritingSubmissionService.sendToTeacher() dòng 369
    public static boolean isRejectedExamSubmission(WritingSubmissionDTO s) {
        return s != null && s.getExamAttemptId() != null && "submitted".equalsIgnoreCase(s.getStatus()) // Bài thuộc đề thi, trạng thái submitted
                && s.getRejectReason() != null && !s.getRejectReason().isBlank(); // và có lý do từ chối
    }
    // ===== MAP promptId -> BÀI CỦA 1 LƯỢT THI =====
    // Gọi từ submitExam/submitExamWithAi/submit và LearnerExamController (trang kết quả đề thi).
    @Transactional(readOnly = true)
    public Map<Long, WritingSubmissionDTO> examSubmissions(Long userId, Long attemptId) { // hàm examSubmissions: đề thi Submissions (trả Map<Long, WritingSubmissionDT…)
        Map<Long, WritingSubmissionDTO> result = new LinkedHashMap<>(); // Map giữ thứ tự chèn
        for (var s : getSubmissionsByLearner(userId)) // Duyệt toàn bộ bài của học viên → WritingSubmissionService.getSubmissionsByLearner() dòng 79
            if (Objects.equals(attemptId, s.getExamAttemptId())) result.put(s.getPromptId(), s); // Chỉ lấy bài thuộc lượt thi attemptId
        return result; // trả result
    }
    // ===== MAP promptId -> BÀI ĐÃ GỬI GV (bất kể lượt nào) =====
    // [Luồng] Gọi từ: WritingSubmissionService.submitExam() dòng 121, WritingSubmissionService.submitExamToTeacherOrAi() dòng 146, LearnerExamService.sendWritingToTeacher() dòng 303, LearnerExamService.sentToTeacherByPrompt() dòng 345
    @Transactional(readOnly = true)
    public Map<Long, WritingSubmissionDTO> sentToTeacherByPrompt(Long userId) { // hàm sentToTeacherByPrompt: đề bài bởi giáo viên đến gửi (trả Map<Long, WritingSubmissionDT…)
        Map<Long, WritingSubmissionDTO> result = new LinkedHashMap<>(); // result = tạo mới LinkedHashMap<>
        for (var s : getSubmissionsByLearner(userId)) // Bài mới nhất trước → WritingSubmissionService.getSubmissionsByLearner() dòng 79
            if (!"submitted".equalsIgnoreCase(s.getStatus()) && !"draft".equalsIgnoreCase(s.getStatus())) // Bỏ bài chỉ chấm AI và bản nháp
                result.putIfAbsent(s.getPromptId(), s); // Chỉ giữ bài mới nhất cho mỗi đề
        return result; // trả result
    }
    // Hàm phụ: chuẩn hóa nội dung bài (đổi xuống dòng về \n, bỏ ký hiệu ①②, cắt khoảng trắng) để so sánh
    // [Luồng] Gọi từ: WritingSubmissionService.saveDraft() dòng 600, 606, WritingSubmissionService.getDraft() dòng 671, 687
    private static String normalizeAnswer(String answer) {
        return Objects.toString(answer, "").replace("\r\n", "\n").replace("\r", "\n").replace("①", "").replace("②", "").trim(); // trả Objects.toString(answer, "").replace("\r\n", "\n"…
    }
    // ===== HÀM NỘP BÀI CHÍNH (private) =====
    // Gọi từ submit() công khai (luyện tập), submitExam() (gửi GV trong đề thi), submitExamWithAi() (chấm AI trong đề thi).
    // teacher=true: gửi GV (trạng thái "waiting"); false: chấm AI (trạng thái "submitted").
    // attemptId != null: bài thuộc đề thi; null: bài luyện tập.
    private WritingSubmissionDTO submit(UserDTO user, Long promptId, String answer, boolean teacher, Long attemptId, String title) {
        if (user.getId() == null || users.findById(user.getId()) // Kiểm tra user trong session có tồn tại trong DB
                .filter(account -> account.getEmail().equalsIgnoreCase(Objects.toString(user.getEmail(), ""))).isEmpty()) // và email khớp
            throw new IllegalArgumentException("Phiên đăng nhập không khớp tài khoản đã lưu trong hệ thống. Vui lòng đăng nhập bằng tài khoản đã đăng ký trước khi nộp bài.");
        if (teacher && !user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gửi Giáo viên chấm là quyền lợi VIP."); // Gửi GV mà không VIP -> HTTP 403
        if (teacher && quotaService != null) {
            var teacherQuota = quotaService.getTeacherReviewQuota(user); // Gọi LearnerQuotaService: kiểm tra lượt gửi GV → LearnerQuotaService.getTeacherReviewQuota() dòng 241
            if (!teacherQuota.canSubmit()) throw new IllegalArgumentException(teacherQuota.message()); // Hết lượt
        }
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE) // Lấy đề đang ACTIVE
                .orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng."));
        answer = Objects.toString(answer, "").trim(); // null -> "" và cắt khoảng trắng
        if (p.getNo() < 51 || p.getNo() > 54 || answer.length() > 6000) // Chỉ chấp nhận câu 51-54 và tối đa 6000 ký tự
            throw new IllegalArgumentException("Bài viết tối đa 6000 ký tự.");
        if (teacher && attemptId == null && !hasAnswer(p.getNo(), answer)) // Gửi GV bài luyện tập mà trống → WritingSubmissionService.hasAnswer() dòng 378
            throw new IllegalArgumentException("Cần có nội dung bài làm để gửi Giáo viên chấm.");
        if (attemptId == null && p.getNo() >= 53 && !hasAnswer(p.getNo(), answer)) // Luyện tập câu 53/54 mà trống → WritingSubmissionService.hasAnswer() dòng 378
            throw new IllegalArgumentException("Câu " + p.getNo() + " không được để trống. Vui lòng viết bài trước khi nộp.");
        WritingSubmissionDTO s = new WritingSubmissionDTO(); // Tạo DTO bài mới
        s.setExamAttemptId(attemptId); // Gắn lượt thi (null nếu luyện tập)
        s.setLearnerId(user.getId()); s.setLearnerName(user.getFullName()); s.setLearnerEmail(user.getEmail()); // Thông tin học viên từ session
        s.setPromptId(p.getId()); s.setQuestionNo(p.getNo()); s.setPrompt(p.getPromptKo()); // Thông tin đề: id, số câu, đề tiếng Hàn
        s.setSourceId(p.getSource()==null?null:p.getSource().getId());s.setChartFilename(p.getChartImage()); // Nguồn đề và tên file ảnh biểu đồ
        s.setHasChart(false); // Mặc định không có biểu đồ dạng dữ liệu
        if(p.getChartJson()!=null && !p.getChartJson().isBlank()) { // Đề có dữ liệu biểu đồ JSON
            try {var rows=json.readTree(p.getChartJson());if(rows.isArray())for(var row:rows) { // Đọc JSON, duyệt từng dòng
                s.getChartItems().add(new WritingSubmissionDTO.ChartItem(row.isArray()?row.path(0).asText():row.path("label").asText(),row.isArray()?row.path(1).asDouble():row.path("value").asDouble(),"100%")); // Dòng dạng [nhãn, giá trị] hoặc {label, value}
            }s.setHasChart(!s.getChartItems().isEmpty());}catch(Exception ex){throw new IllegalArgumentException("Dữ liệu biểu đồ không hợp lệ.");} // Có mục -> hasChart=true; JSON lỗi -> báo lỗi
        }
        boolean hasContent = hasAnswer(p.getNo(), answer); // Bài có nội dung thật không → WritingSubmissionService.hasAnswer() dòng 378
        if (!hasContent) { // Bài trống (chỉ xảy ra với bài đề thi)
            s.setStudentAnswer(""); // Nội dung rỗng
            s.setWordCount(0); // 0 ký tự
            s.setTotalScore(null); // Chưa có điểm
            s.setAiScore(null); // Không chấm AI
            s.setCriteriaScores(new ArrayList<>()); // Không có điểm tiêu chí
            s.setOverallFeedback(null); // Không có nhận xét
        } else { // trường hợp còn lại
            s.setStudentAnswer(answer.trim()); // Lưu nội dung bài
            s.setWordCount(countActualCharacters(p.getNo(), answer)); // Đếm ký tự thực (hàm static bên dưới) → WritingSubmissionService.countActualCharacters() dòng 387
        }
        s.setModelAnswer(p.getNo() <= 52 ? "㉠ " + Objects.toString(p.getKeys1(), "") + "\n㉡ " + Objects.toString(p.getKeys2(), "") : p.getModelAnswer()); // Câu 51-52: đáp án ㉠/㉡; câu 53-54: bài mẫu
        if (p.getNo() <= 52 && (p.getKeys1() == null || p.getKeys2() == null)) s.setModelAnswer(p.getModelAnswer()); // Thiếu key thì dùng bài mẫu
        s.setMaxScore(p.getNo() == 54 ? 50 : p.getNo() == 53 ? 30 : 10); // Điểm tối đa: câu 54=50, 53=30, 51/52=10
        if (hasContent && p.getNo() <= 52 && s.getCriteriaScores().isEmpty()) { // Câu 51-52: tạo 2 tiêu chí ㉠, ㉡ mỗi tiêu chí 5 điểm
            s.setCriteriaScores(new ArrayList<>(List.of(new CriterionScore("Chỗ trống ㉠", 0, 5), new CriterionScore("Chỗ trống ㉡", 0, 5)))); // gọi s.setCriteriaScores()
        }
        s.setTitle(attemptId == null ? "Luyện tập · Viết câu " + p.getNo() : title + " · Viết câu " + p.getNo()); // Tiêu đề bài
        s.setSource(attemptId == null ? "Luyện tập" : "Đề thi"); // Nguồn: luyện tập hay đề thi
        s.setSubmittedAt(LocalDateTime.now().format(FMT)); s.setStatus(teacher ? "waiting" : "submitted"); // Ngày nộp; trạng thái theo kiểu gửi
        s.setDueDeadline(teacher ? "Đang chờ Giáo viên nhận chấm" : (hasContent ? "Đã nộp" : "Đã nộp (đáp án tham khảo)")); // Nhãn hiển thị
        deleteDraft(user.getId(), p.getNo()); // Xóa bản nháp của câu này (đã nộp chính thức) → WritingSubmissionService.deleteDraft() dòng 551
        if (!teacher && hasContent) { // Chấm AI khi không gửi GV và có nội dung
            boolean canGrade = true; // canGrade = true
            if (quotaService != null) { // nếu quotaService có giá trị
                var aiQuota = quotaService.getAiWritingQuota(user, p.getNo()); // Kiểm tra lượt AI còn lại → LearnerQuotaService.getAiWritingQuota() dòng 187
                canGrade = aiQuota.canGrade(); // cập nhật canGrade
                if (!canGrade) { // Hết lượt hoặc không có quyền
                    if (!user.isVip() && p.getNo() > 52) { // Free mà luyện câu 53/54
                        s.setOverallFeedback("Luyện viết và chấm AI câu " + p.getNo() + " yêu cầu gói VIP."); // gọi s.setOverallFeedback()
                    } else { // Hết hạn mức ngày
                        s.setOverallFeedback("Bạn đã sử dụng hết hạn mức " + (user.isVip() ? 20 : 2) + " lượt AI chấm hôm nay."); // gọi s.setOverallFeedback()
                    }
                }
            }
            if (canGrade) { // nếu canGrade
                try { // bắt lỗi cho khối lệnh bên dưới
                    if (aiGradingService != null) { // nếu aiGradingService có giá trị
                        aiGradingService.gradeSubmission(s, p); // Gọi AiGradingService.gradeSubmission() dòng 48: AI ghi điểm/nhận xét vào s
                        if (quotaService != null) quotaService.consumeAiWritingQuota(user); // Trừ 1 lượt AI → LearnerQuotaService.consumeAiWritingQuota() dòng 223
                    }
                } catch (Exception ignored) {} // Lỗi AI không chặn việc lưu bài
            }
        }
        WritingSubmission entityToSave = new WritingSubmission(); // Mặc định tạo dòng mới
        if (attemptId != null) { // Bài đề thi: nếu lượt thi này đã có bài cho đề này thì ghi đè dòng cũ
            WritingSubmissionDTO thisAttemptSub = examSubmissions(user.getId(), attemptId).get(promptId); // thisAttemptSub = kết quả user.getId() → WritingSubmissionService.examSubmissions() dòng 227
            if (thisAttemptSub != null) { // nếu thisAttemptSub có giá trị
                Long key = submissionKey(thisAttemptSub.getId()); // id dạng Long → WritingSubmissionService.submissionKey() dòng 729
                if (key != null) { // nếu key có giá trị
                    entityToSave = submissions.findById(key).orElse(new WritingSubmission()); // Lấy dòng cũ để cập nhật
                }
            }
        }
        save(entityToSave, s); // Hàm phụ save(): ghi entity + payload JSON xuống DB → WritingSubmissionService.save() dòng 748
        if (coinService != null && hasContent && user.getId() != null && attemptId == null) { // Bài luyện tập có nội dung -> thưởng xu
            coinService.earnWritingDailyReward(user.getId()); // Gọi CoinService: thưởng luyện viết trong ngày → CoinService.earnWritingDailyReward() dòng 203
            coinService.earnDailyActiveReward(user.getId()); // Gọi CoinService: thưởng hoạt động trong ngày → CoinService.earnDailyActiveReward() dòng 151
        }
        return s; // Trả bài về caller
    }
    // ===== CHẤM LẠI BẰNG AI =====
    // Gọi từ WritingController khi học viên bấm chấm lại AI.
    public WritingSubmissionDTO regradeWithAi(String id, Long userId) {
        WritingSubmission e = locked(id); // Khóa dòng bài viết → WritingSubmissionService.locked() dòng 735
        WritingSubmissionDTO s = decode(e); // Đọc payload → WritingSubmissionService.decode() dòng 742
        if (!Objects.equals(e.getLearnerId(), userId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND); // Không phải chủ bài -> 404
        WritingPrompt p = prompts.findById(s.getPromptId()).orElse(null); // Lấy đề (có thể null)
        if (aiGradingService != null) { // nếu aiGradingService có giá trị
            aiGradingService.gradeSubmission(s, p); // Chấm lại bằng AI → AiGradingService.gradeSubmission() dòng 48
        }
        save(e, s); // Lưu kết quả → WritingSubmissionService.save() dòng 748
        return s; // trả s
    }
    // ===== GỬI BÀI LUYỆN TẬP ĐÃ CHẤM AI CHO GIÁO VIÊN =====
    // Chỉ đổi trạng thái, tuyệt đối không nhận lại nội dung bài sau khi người học đã xem đáp án.
    // Gọi từ WritingController (nút "Gửi Giáo viên chấm" ở trang phản hồi).
    public void sendToTeacher(String id, UserDTO user) {
        if (!user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN); // Không VIP -> HTTP 403
        if (quotaService != null) { // nếu quotaService có giá trị
            var teacherQuota = quotaService.getTeacherReviewQuota(user); // Kiểm tra lượt gửi GV → LearnerQuotaService.getTeacherReviewQuota() dòng 241
            if (!teacherQuota.canSubmit()) throw new IllegalArgumentException(teacherQuota.message()); // nếu !teacherQuota.canSubmit() -> báo lỗi
        }
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e); // Khóa dòng và đọc payload → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if (!Objects.equals(e.getLearnerId(), user.getId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND); // Không phải chủ bài -> 404
        if (!"submitted".equals(s.getStatus())) throw new IllegalArgumentException("Bài đã được gửi chấm."); // Chỉ gửi được bài "submitted"
        // Bị GV từ chối thì phải làm lại (tạo bài mới) mới được gửi; không gửi lại chính bản đã bị từ chối.
        if (isRejectedExamSubmission(s) || (s.getRejectReason() != null && !s.getRejectReason().isBlank())) // → WritingSubmissionService.isRejectedExamSubmission() dòng 220
            throw new IllegalArgumentException("Giáo viên đã từ chối chấm bài này. Hãy làm lại để gửi lại Giáo viên chấm."); // báo lỗi: Giáo viên đã từ chối chấm bài này. Hãy làm lại để…
        if (!hasAnswer(s.getQuestionNo(), s.getStudentAnswer())) // Bài trống → WritingSubmissionService.hasAnswer() dòng 378
            throw new IllegalArgumentException("Bài chưa có nội dung nên không thể gửi Giáo viên chấm.");
        s.setStatus("waiting"); s.setDueDeadline("Đang chờ Giáo viên nhận chấm"); s.setRejectReason(null); save(e,s); // Chuyển sang chờ GV và lưu → WritingSubmissionService.save() dòng 748
    }
    // ===== BÀI CÓ NỘI DUNG KHÔNG? =====
    // Câu 51-52: bỏ ký hiệu ㉠/㉡ trước khi kiểm tra rỗng.
    // [Luồng] Gọi từ: WritingSubmissionService.submitExamToTeacherOrAi() dòng 142, WritingSubmissionService.submitExamWithAi() dòng 156, WritingSubmissionService.examSendBlockReason() dòng 206, 213, WritingSubmissionService.submit() dòng 266, 268, 281, WritingSubmissionService.sendToTeacher() dòng 371, WritingSubmissionService.saveDraft() dòng 595 … (+2 nơi khác)
    public static boolean hasAnswer(int no, String answer) {
        String content = Objects.toString(answer, ""); // null -> ""
        if (no <= 52) content = content.replace("㉠", "").replace("㉡", ""); // Bỏ ký hiệu chỗ trống
        return !content.isBlank(); // Còn chữ -> có nội dung
    }

    // ===== ĐẾM SỐ KÝ TỰ THỰC TẾ HỌC VIÊN VIẾT =====
    // Với câu 51, 52: tách theo từng dòng và loại bỏ tiền tố định dạng "㉠", "㉡" để đếm chính xác số ký tự học viên nhập cho từng ô.
    // [Luồng] Gọi từ: WritingSubmissionService.submit() dòng 291, WritingSubmissionService.saveDraft() dòng 629, FullMockHistorySeeder.writingResult() dòng 228
    public static int countActualCharacters(int no, String answer) {
        if (answer == null || answer.isBlank()) return 0; // Trống -> 0
        if (no <= 52) { // Câu 51-52
            int count = 0; // count = 0
            for (String line : answer.split("\\r?\\n")) { // Tách từng dòng
                String trimmed = line.trim();
                if (trimmed.startsWith("㉠")) { // Bỏ tiền tố ㉠
                    trimmed = trimmed.substring(1).trim(); // cập nhật trimmed
                } else if (trimmed.startsWith("㉡")) { // Bỏ tiền tố ㉡
                    trimmed = trimmed.substring(1).trim(); // cập nhật trimmed
                }
                count += trimmed.length(); // Cộng số ký tự dòng
            }
            return count; // trả count
        }
        return answer.trim().length(); // Câu 53-54: đếm toàn bộ ký tự
    }
    // ===== GIÁO VIÊN NHẬN CHẤM BÀI =====
    // Gọi từ MentorController (nút "Nhận chấm"). Trả false nếu bài không còn ở trạng thái chờ.
    public boolean claimSubmission(String id, UserDTO teacher) {
        requireTeacher(teacher); // Hàm phụ: chỉ Mentor, sai -> HTTP 403 → WritingSubmissionService.requireTeacher() dòng 724
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e); // Khóa dòng (tránh 2 GV nhận cùng lúc) và đọc payload → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if (!("waiting".equals(s.getStatus()) || "appeal".equals(s.getStatus()))) return false; // Chỉ nhận bài đang chờ hoặc đang khiếu nại
        if ("appeal".equals(s.getStatus()) && !Objects.equals(e.getMentorId(), teacher.getId())) return false; // Khiếu nại chỉ GV cũ được nhận
        s.setStatus("claimed"); s.setMentorId(teacher.getId()); s.setMentorName(teacher.getFullName()); // Gán GV
        s.setDueDeadline("Đang chấm"); save(e,s); return true; // Lưu và báo thành công → WritingSubmissionService.save() dòng 748
    }
    // ===== GIÁO VIÊN TỪ CHỐI CHẤM =====
    // Gọi từ MentorController. Bài quay về trạng thái "submitted" kèm lý do, gửi thông báo cho học viên.
    public boolean rejectSubmission(String id, UserDTO teacher, String reason) {
        requireTeacher(teacher); // Chỉ Mentor → WritingSubmissionService.requireTeacher() dòng 724
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e); // Khóa và đọc → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if (!"waiting".equalsIgnoreCase(s.getStatus())) return false; // Chỉ từ chối bài đang chờ
        String rejectMsg = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Giáo viên từ chối yêu cầu chấm bài."; // Lý do do GV nhập hoặc mặc định
        s.setStatus("submitted"); s.setMentorId(null); s.setMentorName(null); // Trả bài về, bỏ GV
        s.setDueDeadline("Giáo viên từ chối chấm bài"); s.setRejectReason(rejectMsg); save(e, s); // Ghi lý do và lưu → WritingSubmissionService.save() dòng 748
        notify(s, "Yêu cầu chấm bài bị từ chối", "Giáo viên từ chối chấm bài của bạn. Lý do: " + rejectMsg); // Hàm phụ notify(): lưu thông báo cho học viên → WritingSubmissionService.notify() dòng 769
        return true;
    }
    // ===== GIÁO VIÊN CHẤM BÀI / XỬ LÝ KHIẾU NẠI =====
    // Gọi từ MentorController khi GV bấm "Hoàn tất chấm".
    // criteria: điểm từng chỗ trống (câu 51-52); total: tổng điểm (câu 53-54);
    // decision: "revise" (sửa điểm) / "uphold" (giữ nguyên) khi đang khiếu nại; message: lời nhắn khi xử lý khiếu nại.
    public boolean gradeSubmission(String id, UserDTO teacher, Map<String,Integer> criteria, Integer total,
                                   String feedback, String model, String decision, String message) { // feedback = nhận xét; model = model; decision = decision; message = nội dung
        requireTeacher(teacher); // Chỉ Mentor → WritingSubmissionService.requireTeacher() dòng 724
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e); // Khóa và đọc → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if (!Objects.equals(e.getMentorId(), teacher.getId()) || !("claimed".equals(s.getStatus()) || "appeal".equals(s.getStatus()))) return false; // Phải là GV đã nhận và bài đang chấm/khiếu nại
        boolean appeal = s.isAppealUsed() && !s.isAppealResolved(); // Đang xử lý khiếu nại chưa giải quyết
        if (appeal && !Set.of("revise", "uphold").contains(Objects.toString(decision, ""))) // Khiếu nại bắt buộc chọn quyết định
            throw new IllegalArgumentException("Chọn sửa kết quả hoặc giữ nguyên kết quả khiếu nại.");
        if (message != null && message.length() > 2000) throw new IllegalArgumentException("Lời nhắn tối đa 2000 ký tự."); // Giới hạn lời nhắn
        if (appeal && "uphold".equals(decision)) { // Giữ nguyên điểm: chỉ cần lời giải thích
            if (message == null || message.isBlank()) throw new IllegalArgumentException("Vui lòng giải thích lý do giữ nguyên kết quả.");
        } else { // Chấm mới hoặc sửa điểm
            if (feedback == null || feedback.isBlank() || feedback.length() > 6000) throw new IllegalArgumentException("Nhận xét bắt buộc, tối đa 6000 ký tự."); // Bắt buộc nhận xét
            int score = 0;
            if (s.getQuestionNo() >= 53) { // Câu 53-54: chấm tổng điểm
                if (total == null || total < 0 || total > s.getMaxScore()) throw new IllegalArgumentException("Điểm phải từ 0 đến " + s.getMaxScore() + "."); // nếu total chưa có hoặc total < 0 hoặc total > s.getMaxScore() -> báo lỗi
                score = total; // cập nhật score
            } else { // Câu 51-52: chấm từng chỗ trống
                for (CriterionScore c : s.getCriteriaScores()) { // duyệt từng c trong s.getCriteriaScores(
                    Integer value = criteria.get(c.getName()); // Điểm GV nhập cho tiêu chí này (form gửi lên)
                    if (value == null || value < 0 || value > c.getMax()) throw new IllegalArgumentException("Điểm mỗi chỗ trống phải từ 0 đến " + c.getMax()); // nếu value chưa có hoặc value < 0 hoặc value > c.getMax() -> báo lỗi
                    c.setScore(value); score += value; // Ghi điểm tiêu chí và cộng dồn
                }
            }
            s.setTotalScore(score); s.setOverallFeedback(feedback.trim()); // Ghi tổng điểm và nhận xét
            if (model != null && !model.isBlank()) s.setModelAnswer(model.trim()); // GV cung cấp bài mẫu mới
            s.setGradedAt(LocalDateTime.now().format(FMT)); // Ngày chấm
        }
        if (appeal) { // Đánh dấu khiếu nại đã giải quyết
            s.setAppealResolved(true); // gọi s.setAppealResolved()
            s.setAppealDecision(decision); // gọi s.setAppealDecision()
            s.setAppealMessage(message); // gọi s.setAppealMessage()
            s.setAppealResolvedAt(LocalDateTime.now().format(FMT)); // gọi s.setAppealResolvedAt()
            s.setGradedAt(LocalDateTime.now().format(FMT)); // gọi s.setGradedAt()
        }
        s.setStatus("graded"); s.setDueDeadline("Đã chấm"); save(e,s); // Chuyển "graded" và lưu → WritingSubmissionService.save() dòng 748
        notify(s, appeal ? "Đã xử lý khiếu nại điểm bài Viết" : "Giáo viên đã chấm bài Viết", appeal // Gửi thông báo cho học viên → WritingSubmissionService.notify() dòng 769
            ? "Kết quả: " + s.getOriginalScore() + " → " + s.getTotalScore() + "/" + s.getMaxScore() + ". Xem nhận xét và lời nhắn của Giáo viên." // Nội dung khi khiếu nại
            : "Bài viết câu " + s.getQuestionNo() + ": " + s.getTotalScore() + "/" + s.getMaxScore() + "."); // Nội dung khi chấm thường
        return true;
    }

    // ===== LƯU NHÁP KẾT QUẢ CHẤM CỦA GIÁO VIÊN =====
    // Lưu tạm điểm và nhận xét đang chấm dở của Giáo viên; giữ nguyên trạng thái claimed/appeal, không gửi thông báo cho học viên.
    // Gọi từ MentorController (nút "Lưu nháp").
    public boolean saveGradingDraft(String id, UserDTO teacher, Map<String, Integer> criteria, Integer total,
                                    String feedback, String model, String decision, String message) { // feedback = nhận xét; model = model; decision = decision; message = nội dung
        requireTeacher(teacher); // Chỉ Mentor → WritingSubmissionService.requireTeacher() dòng 724
        WritingSubmission e = locked(id); // Khóa dòng → WritingSubmissionService.locked() dòng 735
        WritingSubmissionDTO s = decode(e); // Đọc payload → WritingSubmissionService.decode() dòng 742
        if (!Objects.equals(e.getMentorId(), teacher.getId()) || !("claimed".equals(s.getStatus()) || "appeal".equals(s.getStatus()))) { // Phải đúng GV đang chấm
            return false;
        }
        if (feedback != null && feedback.length() > 6000) { // Giới hạn nhận xét
            throw new IllegalArgumentException("Nhận xét tối đa 6000 ký tự."); // báo lỗi: Nhận xét tối đa 6000 ký tự.
        }
        if (message != null && message.length() > 2000) { // Giới hạn lời nhắn
            throw new IllegalArgumentException("Lời nhắn tối đa 2000 ký tự."); // báo lỗi: Lời nhắn tối đa 2000 ký tự.
        }
        if (s.getQuestionNo() >= 53) { // Câu 53-54: tổng điểm (có thể bỏ trống)
            if (total != null) { // nếu total có giá trị
                if (total < 0 || total > s.getMaxScore()) { // nếu total < 0 hoặc total > s.getMaxScore()
                    throw new IllegalArgumentException("Điểm phải từ 0 đến " + s.getMaxScore() + "."); // báo lỗi: Điểm phải từ 0 đến
                }
                s.setTotalScore(total); // gọi s.setTotalScore()
            } else { // trường hợp còn lại
                s.setTotalScore(null); // Chưa nhập điểm
            }
        } else { // Câu 51-52: điểm từng chỗ trống
            int score = 0; // score = 0
            boolean hasAnyCriterion = false; // Có nhập ít nhất 1 tiêu chí không
            for (CriterionScore c : s.getCriteriaScores()) { // duyệt từng c trong s.getCriteriaScores(
                Integer value = criteria != null ? criteria.get(c.getName()) : null; // Điểm GV nhập
                if (value != null) { // nếu value có giá trị
                    if (value < 0 || value > c.getMax()) { // nếu value < 0 hoặc value > c.getMax()
                        throw new IllegalArgumentException("Điểm mỗi chỗ trống phải từ 0 đến " + c.getMax()); // báo lỗi: Điểm mỗi chỗ trống phải từ 0 đến
                    }
                    c.setScore(value); // gọi c.setScore()
                    score += value; // cập nhật score
                    hasAnyCriterion = true; // cập nhật hasAnyCriterion
                } else { // trường hợp còn lại
                    c.setScore(0); // Chưa nhập -> 0
                }
            }
            s.setTotalScore(hasAnyCriterion ? score : null); // Có nhập thì lưu tổng, không thì null
        }
        s.setOverallFeedback(feedback != null && !feedback.isBlank() ? feedback.trim() : null); // Nhận xét nháp
        s.setModelAnswer(model != null && !model.isBlank() ? model.trim() : null); // Bài mẫu nháp
        if (s.isAppealUsed() && !s.isAppealResolved()) { // Đang khiếu nại: lưu quyết định/lời nhắn nháp
            if (decision != null && Set.of("revise", "uphold").contains(decision)) { // nếu decision có giá trị và Set.of("revise", "uphold").contains(decision)
                s.setAppealDecision(decision); // gọi s.setAppealDecision()
            }
            s.setAppealMessage(message != null && !message.isBlank() ? message.trim() : null); // gọi s.setAppealMessage()
        }
        save(e, s); // Lưu (trạng thái không đổi) → WritingSubmissionService.save() dòng 748
        return true; // trả true
    }
    // ===== HỌC VIÊN KHIẾU NẠI ĐIỂM =====
    // Gọi từ WritingController. Mỗi bài chỉ khiếu nại 1 lần; lưu lại điểm/nhận xét gốc để so sánh.
    public boolean appealSubmission(String id, Long learnerId, String reason) {
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e); // Khóa và đọc → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if (!Objects.equals(e.getLearnerId(), learnerId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND); // Không phải chủ bài -> 404
        if (!"graded".equals(s.getStatus()) || s.isAppealUsed()) return false; // Chỉ bài đã chấm và chưa khiếu nại
        if (reason == null || reason.trim().length() < 10 || reason.length() > 2000) throw new IllegalArgumentException("Lý do cần từ 10 đến 2000 ký tự.");
        s.setAppealUsed(true); s.setOriginalScore(s.getTotalScore()); s.setOriginalFeedback(s.getOverallFeedback()); // Đánh dấu đã khiếu nại, lưu điểm/nhận xét gốc
        s.setOriginalModelAnswer(s.getModelAnswer()); s.setOriginalGradedAt(s.getGradedAt()); // Lưu bài mẫu, ngày chấm gốc
        s.setAppealedAt(LocalDateTime.now().format(FMT)); // Thời điểm khiếu nại
        s.setAppealReason(reason.trim()); s.setStatus("appeal"); save(e,s); return true; // Ghi lý do, chuyển "appeal", lưu → WritingSubmissionService.save() dòng 748
    }
    // ===== HỌC VIÊN HỎI GIÁO VIÊN VỀ BÀI ĐÃ CHẤM =====
    // [Luồng] Gọi từ: WritingController.ask() dòng 545
    public boolean askQuestion(String id, Long userId, String question) {
        WritingSubmission e=locked(id); WritingSubmissionDTO s=decode(e); // Khóa và đọc → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if (!Objects.equals(e.getLearnerId(),userId) || s.getTotalScore()==null) return false; // Phải là chủ bài và bài đã có điểm
        if(question==null || question.trim().length()<5 || question.length()>2000) return false; // Câu hỏi 5-2000 ký tự
        s.setStudentQuestion(question.trim());save(e,s);return true; // Lưu câu hỏi → WritingSubmissionService.save() dòng 748
    }
    // ===== XÓA NHÁP CỦA 1 CÂU =====
    // Xoá bỏ nháp của user cho câu này (ví dụ khi đã nộp bài).
    // [Luồng] Gọi từ: WritingSubmissionService.submit() dòng 303
    @Transactional
    public void deleteDraft(Long userId, int questionNo) { // hàm deleteDraft: xóa Draft
        deleteDraft(userId, questionNo, null); // Gọi bản đầy đủ, không lọc theo đề → WritingSubmissionService.deleteDraft() dòng 558
    }

    // ===== XÓA NHÁP (có lọc theo đề) =====
    // [Luồng] Gọi từ: WritingSubmissionService.deleteDraft() dòng 552
    @Transactional
    public void deleteDraft(Long userId, int questionNo, Long promptId) { // hàm deleteDraft: xóa Draft
        if (userId == null) return; // Khách -> không có nháp
        List<WritingSubmission> drafts = submissions.findByLearnerId(userId).stream() // Tất cả bài của học viên → WritingSubmissionRepository.findByLearnerId() dòng 16
                .filter(e -> {
                    try { // bắt lỗi cho khối lệnh bên dưới
                        WritingSubmissionDTO s = json.readValue(e.getPayload(), WritingSubmissionDTO.class); // Đọc payload
                        boolean match = "draft".equalsIgnoreCase(s.getStatus()) && s.getQuestionNo() == questionNo; // Nháp đúng số câu
                        if (match && promptId != null) {
                            match = Objects.equals(s.getPromptId(), promptId); // Lọc thêm theo đề nếu có
                        }
                        return match; // trả match
                    } catch (Exception ex) { return false; } // Payload lỗi -> bỏ qua
                }).toList(); // ra danh sách
        if (!drafts.isEmpty()) { // nếu !drafts rỗng
            submissions.deleteAll(drafts); // Xóa các nháp tìm được
            try { submissions.flush(); } catch (Exception ignored) {} // Đẩy lệnh xóa xuống DB ngay
        }
    }

    // ===== LƯU NHÁP BÀI VIẾT =====
    // Luu nhap bai viet (dang lam do). Moi user+prompt chi giu 1 nhap moi nhat.
    // [Luồng] Gọi từ: WritingController.saveDraft() dòng 206
    @Transactional
    public WritingSubmissionDTO saveDraft(UserDTO user, Long promptId, String answer) { // hàm saveDraft: lưu Draft (trả WritingSubmissionDTO)
        return saveDraft(user, promptId, answer, 0); // Gọi bản đầy đủ, thời gian làm = 0 → WritingSubmissionService.saveDraft() dòng 588
    }

    // ===== LƯU NHÁP BÀI VIẾT (kèm thời gian làm bài) =====
    // Gọi từ WritingController (tự lưu định kỳ / beacon khi rời trang).
    @Transactional
    public WritingSubmissionDTO saveDraft(UserDTO user, Long promptId, String answer, int durationSeconds) { // hàm saveDraft: lưu Draft (trả WritingSubmissionDTO)
        if (user == null || user.getId() == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED); // Chưa đăng nhập -> HTTP 401
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE) // Đề đang ACTIVE
                .orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng."));

        String cleanAnswer = Objects.toString(answer, "").trim(); // Chuẩn hóa nội dung
        // Không lưu nháp nếu bài hoàn toàn trống hoặc câu 51/52 chưa có ký tự trả lời
        if (cleanAnswer.isEmpty() || (p.getNo() <= 52 && !hasAnswer(p.getNo(), cleanAnswer))) { // → WritingSubmissionService.hasAnswer() dòng 378
            return null; // trả null
        }

        // Tránh beacon gửi sau khi submit: nếu nội dung trùng với bài đã nộp của prompt này thì bỏ qua
        String normalizedClean = normalizeAnswer(cleanAnswer); // → WritingSubmissionService.normalizeAnswer() dòng 245
        boolean alreadySubmitted = submissions.findByLearnerId(user.getId()).stream() // alreadySubmitted = kết quả submissions.findByLearnerId() → WritingSubmissionRepository.findByLearnerId() dòng 16
                .filter(e -> Objects.equals(e.getPromptId(), promptId)) // Bài cùng đề
                .map(this::decodeSafe) // Đọc payload an toàn (lỗi -> null) → WritingSubmissionService.decodeSafe() dòng 701
                .filter(Objects::nonNull)
                .filter(s -> !"draft".equalsIgnoreCase(s.getStatus())) // Không phải nháp (đã nộp)
                .anyMatch(s -> normalizedClean.equals(normalizeAnswer(s.getStudentAnswer()))); // Nội dung trùng → WritingSubmissionService.normalizeAnswer() dòng 245
        if (alreadySubmitted) { // nếu alreadySubmitted
            return null; // Bỏ qua, không tạo nháp thừa
        }

        Optional<WritingSubmission> existing = submissions.findByLearnerId(user.getId()).stream() // Tìm nháp cũ của đề này → WritingSubmissionRepository.findByLearnerId() dòng 16
                .filter(e -> Objects.equals(e.getPromptId(), promptId))
                .filter(e -> { // lọc phần tử
                    try { return "draft".equalsIgnoreCase(json.readValue(e.getPayload(), WritingSubmissionDTO.class).getStatus()); } // tiếp câu lệnh của dòng trên
                    catch (Exception ex) { return false; } // nếu gặp lỗi Exception
                }).findFirst(); // lấy phần tử đầu tiên
        WritingSubmission entity = existing.orElse(new WritingSubmission()); // Có thì cập nhật, không thì tạo mới
        WritingSubmissionDTO s; // khai báo biến s
        if (existing.isPresent()) { // nếu existing.isPresent()
            s = decode(entity); // Đọc nháp cũ → WritingSubmissionService.decode() dòng 742
        } else { // Tạo nháp mới với thông tin học viên và đề
            s = new WritingSubmissionDTO(); // cập nhật s
            s.setLearnerId(user.getId()); s.setLearnerName(user.getFullName()); s.setLearnerEmail(user.getEmail()); // gọi s.setLearnerId()
            s.setPromptId(p.getId()); s.setQuestionNo(p.getNo()); s.setPrompt(p.getPromptKo()); // gọi s.setPromptId()
            s.setMaxScore(p.getNo() == 54 ? 50 : p.getNo() == 53 ? 30 : 10); // gọi s.setMaxScore()
            s.setTitle("Nhap · Viet cau " + p.getNo()); s.setSource("Luyen tap"); // gọi s.setTitle()
        }
        s.setStudentAnswer(cleanAnswer); // Cập nhật nội dung
        s.setWordCount(countActualCharacters(p.getNo(), cleanAnswer)); // Cập nhật số ký tự → WritingSubmissionService.countActualCharacters() dòng 387
        s.setStatus("draft"); // Trạng thái nháp
        s.setSubmittedAt(LocalDateTime.now().format(FMT)); // Thời điểm lưu
        s.setDueDeadline("Đang làm dở"); // gọi s.setDueDeadline()
        if (durationSeconds > 0) { // nếu durationSeconds > 0
            s.setDurationSeconds(durationSeconds); // Lưu thời gian đã làm
        }
        save(entity, s); // Ghi DB → WritingSubmissionService.save() dòng 748
        return s; // trả s
    }

    // ===== LẤY NHÁP MỚI NHẤT =====
    // Lay nhap moi nhat cua user cho cau nay (null neu khong co). Tu dong don dep neu draft trung voi bai da nop.
    // [Luồng] Gọi từ: PracticeController.preparePractice() dòng 257
    @Transactional
    public WritingSubmissionDTO getDraft(Long userId, int questionNo) { // hàm getDraft: lấy Draft (trả WritingSubmissionDTO)
        return getDraft(userId, questionNo, null); // Gọi bản đầy đủ, không lọc theo đề → WritingSubmissionService.getDraft() dòng 651
    }

    // ===== LẤY NHÁP MỚI NHẤT (có lọc theo đề) =====
    // Gọi từ WritingController khi mở trang làm bài để khôi phục nội dung đang viết dở.
    @Transactional
    public WritingSubmissionDTO getDraft(Long userId, int questionNo, Long promptId) { // hàm getDraft: lấy Draft (trả WritingSubmissionDTO)
        if (userId == null) return null; // Khách -> không có nháp
        List<WritingSubmission> userSubs = submissions.findByLearnerId(userId); // Tất cả bài của học viên → WritingSubmissionRepository.findByLearnerId() dòng 16
        Optional<WritingSubmission> draftOpt = userSubs.stream() // draftOpt = kết quả userSubs.stream()
                .filter(e -> { // lọc phần tử
                    try { // bắt lỗi cho khối lệnh bên dưới
                        WritingSubmissionDTO s = json.readValue(e.getPayload(), WritingSubmissionDTO.class); // s = kết quả json.readValue()
                        boolean match = "draft".equalsIgnoreCase(s.getStatus()) && s.getQuestionNo() == questionNo; // Nháp đúng số câu
                        if (match && promptId != null) {
                            match = Objects.equals(s.getPromptId(), promptId); // Đúng đề
                        }
                        return match; // trả match
                    } catch (Exception ex) { return false; } // nếu gặp lỗi Exception
                })
                .max(Comparator.comparingLong(WritingSubmission::getId)); // Lấy nháp có id lớn nhất (mới nhất)

        if (draftOpt.isEmpty()) return null; // Không có nháp

        WritingSubmission draftEntity = draftOpt.get(); // draftEntity = kết quả draftOpt.get()
        WritingSubmissionDTO draft = decode(draftEntity); // Đọc payload nháp → WritingSubmissionService.decode() dòng 742
        String draftAns = normalizeAnswer(draft.getStudentAnswer()); // Nội dung đã chuẩn hóa → WritingSubmissionService.normalizeAnswer() dòng 245

        if (draftAns.isEmpty()) { // Nháp rỗng -> xóa luôn
            submissions.delete(draftEntity); // gọi submissions.delete()
            try { submissions.flush(); } catch (Exception ignored) {} // ghi ngay xuống DB; lỗi thì bỏ qua
            return null; // trả null
        }

        // Nếu nội dung bản nháp trùng khớp với một bài đã nộp trước đó thì đây là tàn dư cũ -> dọn dẹp và trả về null
        Long targetPromptId = promptId != null ? promptId : draft.getPromptId(); // Đề cần so sánh
        boolean matchesSubmitted = userSubs.stream() // matchesSubmitted = kết quả userSubs.stream()
                .map(this::decodeSafe) // chuyển đổi từng phần tử → WritingSubmissionService.decodeSafe() dòng 701
                .filter(Objects::nonNull) // lọc phần tử
                .filter(s -> !"draft".equalsIgnoreCase(s.getStatus()) // Bài đã nộp
                        && s.getQuestionNo() == questionNo // cùng câu
                        && (targetPromptId == null || Objects.equals(s.getPromptId(), targetPromptId))) // cùng đề
                .anyMatch(s -> draftAns.equals(normalizeAnswer(s.getStudentAnswer()))); // nội dung trùng → WritingSubmissionService.normalizeAnswer() dòng 245

        if (matchesSubmitted) { // Nháp thừa -> xóa
            submissions.delete(draftEntity); // gọi submissions.delete()
            try { submissions.flush(); } catch (Exception ignored) {} // ghi ngay xuống DB; lỗi thì bỏ qua
            return null; // trả null
        }

        return draft; // Trả nháp hợp lệ
    }


    // Hàm phụ: đọc payload JSON, lỗi thì trả null thay vì ném exception
    // [Luồng] Gọi từ: WritingSubmissionService.saveDraft() dòng 603, WritingSubmissionService.getDraft() dòng 682
    private WritingSubmissionDTO decodeSafe(WritingSubmission e) {
        try { // bắt lỗi cho khối lệnh bên dưới
            return json.readValue(e.getPayload(), WritingSubmissionDTO.class); // trả kết quả của json.readValue()
        } catch (Exception ex) { // nếu gặp lỗi Exception
            return null; // trả null
        }
    }
    // ===== HỌC VIÊN ĐÁNH GIÁ BÀI CHẤM (1-5 sao) =====
    // [Luồng] Gọi từ: WritingController.rate() dòng 558
    public boolean rateSubmission(String id, Long userId, int rating) {
        WritingSubmission e=locked(id); WritingSubmissionDTO s=decode(e); // Khóa và đọc → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if(!Objects.equals(e.getLearnerId(),userId) || s.getTotalScore()==null || rating<1 || rating>5) return false; // Chủ bài, đã có điểm, 1-5 sao
        s.setRating(rating);save(e,s);return true; // Lưu đánh giá → WritingSubmissionService.save() dòng 748
    }
    // ===== GIÁO VIÊN TRẢ LỜI CÂU HỎI CỦA HỌC VIÊN =====
    // [Luồng] Gọi từ: TeacherPortalController.replyAsk() dòng 421
    public boolean replyQuestion(String id, UserDTO teacher, String reply) {
        requireTeacher(teacher);WritingSubmission e=locked(id);WritingSubmissionDTO s=decode(e); // Kiểm tra quyền GV, khóa và đọc → WritingSubmissionService.requireTeacher() dòng 724 → WritingSubmissionService.locked() dòng 735 → WritingSubmissionService.decode() dòng 742
        if(!Objects.equals(e.getMentorId(),teacher.getId()) || reply==null || reply.isBlank() || reply.length()>2000) return false; // Đúng GV chấm, nội dung hợp lệ
        s.setTeacherReply(reply.trim());save(e,s);return true; // Lưu câu trả lời → WritingSubmissionService.save() dòng 748
    }
    // Hàm phụ: chỉ cho Mentor hoặc Admin, sai -> HTTP 403
    // [Luồng] Gọi từ: WritingSubmissionService.claimSubmission() dòng 407, WritingSubmissionService.rejectSubmission() dòng 417, WritingSubmissionService.gradeSubmission() dòng 432, WritingSubmissionService.saveGradingDraft() dòng 477, WritingSubmissionService.replyQuestion() dòng 718
    private void requireTeacher(UserDTO t) {
        if(t==null || !t.isMentor()) throw new ResponseStatusException(HttpStatus.FORBIDDEN); // nếu t==null hoặc !t.isMentor() -> báo lỗi
    }
    // Hàm phụ: chuyển id dạng chuỗi -> Long, sai định dạng trả null
    // [Luồng] Gọi từ: WritingSubmissionService.getById() dòng 94, WritingSubmissionService.deleteSeeded() dòng 191, WritingSubmissionService.submit() dòng 330, WritingSubmissionService.locked() dòng 736
    private static Long submissionKey(String id) {
        try { return id == null ? null : Long.valueOf(id); } // chuỗi -> Long (null giữ nguyên)
        catch (NumberFormatException ex) { return null; } // nếu gặp lỗi NumberFormatException
    }
    // Hàm phụ: lấy bài viết và khóa dòng DB (WritingSubmissionRepository.findForUpdate - khóa bi quan) để tránh 2 thao tác ghi đè nhau
    // [Luồng] Gọi từ: WritingSubmissionService.submitExam() dòng 126, WritingSubmissionService.submitExamWithAi() dòng 161, WritingSubmissionService.regradeWithAi() dòng 346, WritingSubmissionService.sendToTeacher() dòng 365, WritingSubmissionService.claimSubmission() dòng 408, WritingSubmissionService.rejectSubmission() dòng 418 … (+6 nơi khác)
    private WritingSubmission locked(String id) {
        Long key = submissionKey(id); // key = submissionKey(id) → WritingSubmissionService.submissionKey() dòng 729
        if (key == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND); // id sai -> 404
        return submissions.findForUpdate(key).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)); // Không có -> 404 → WritingSubmissionRepository.findForUpdate() dòng 20
    }
    // Hàm phụ: đọc payload JSON của entity thành DTO, lỗi -> IllegalStateException
    // [Luồng] Gọi từ: WritingSubmissionService.getAllSubmissions() dòng 74, WritingSubmissionService.getSubmissionsByLearner() dòng 80, WritingSubmissionService.getById() dòng 95, WritingSubmissionService.submitExam() dòng 127, WritingSubmissionService.submitExamWithAi() dòng 162, WritingSubmissionService.regradeWithAi() dòng 347 … (+11 nơi khác)
    private WritingSubmissionDTO decode(WritingSubmission e) {
        try { return json.readValue(e.getPayload(), WritingSubmissionDTO.class); } // đọc JSON payload thành WritingSubmissionDTO
        catch(Exception ex) { throw new IllegalStateException("Không đọc được bài viết đã lưu.",ex); } // nếu gặp lỗi Exception
    }
    // Hàm phụ: ghi DTO vào entity (các cột tra cứu + payload JSON) rồi lưu DB
    // [Luồng] Gọi từ: WritingSubmissionService.submitExam() dòng 130, WritingSubmissionService.submitExamWithAi() dòng 173, WritingSubmissionService.recordExamResult() dòng 185, WritingSubmissionService.submit() dòng 336, WritingSubmissionService.regradeWithAi() dòng 353, WritingSubmissionService.sendToTeacher() dòng 373 … (+9 nơi khác)
    private void save(WritingSubmission e, WritingSubmissionDTO s) {
        e.setUserId(s.getLearnerId()); e.setLearnerId(s.getLearnerId()); e.setPromptId(s.getPromptId()); // Cột người dùng, học viên, đề
        e.setMode(s.getExamAttemptId() == null ? "PRACTICE" : "EXAM"); // Chế độ: luyện tập / đề thi
        e.setMentorId(s.getMentorId()); // GV đang chấm
        // CHECK của bảng SQL Server dùng các trạng thái này; payload giữ trạng thái chi tiết cho UI và khiếu nại.
        e.setStatus(switch (s.getStatus()) { // Ánh xạ trạng thái chi tiết -> trạng thái cột DB
            case "draft" -> "DRAFT"; // trường hợp "draft"
            case "submitted" -> "DRAFT"; // trường hợp "submitted"
            case "waiting", "appeal" -> "WAITING_MENTOR"; // trường hợp "waiting", "appeal"
            case "claimed" -> "GRADING"; // trường hợp "claimed"
            case "graded" -> "GRADED"; // trường hợp "graded"
            default -> throw new IllegalStateException("Trạng thái bài viết không hợp lệ: " + s.getStatus()); // các trường hợp khác
        });
        try { e.setPayload(json.writeValueAsString(s)); } catch(Exception ex) { throw new IllegalStateException(ex); } // Ghi payload lần 1
        e = submissions.save(e); // Lưu để có id (bài mới)
        s.setId(e.getId().toString()); // Gắn id vào DTO
        s.setChartImage(s.getChartFilename() == null || s.getSourceId() == null ? null : "/writing/submission/" + s.getId() + "/chart"); // URL ảnh biểu đồ (cần id)
        try { e.setPayload(json.writeValueAsString(s)); } catch(Exception ex) { throw new IllegalStateException(ex); } // Ghi payload lần 2 (có id); JPA tự flush khi commit
    }
    // Hàm phụ: tạo thông báo cho học viên với link tới trang phản hồi bài viết
    // [Luồng] Gọi từ: WritingSubmissionService.rejectSubmission() dòng 423, WritingSubmissionService.gradeSubmission() dòng 466
    private void notify(WritingSubmissionDTO s,String title,String message) {
        UserNotification n=new UserNotification(); n.setUserId(s.getLearnerId());n.setTitle(title);n.setMessage(message); // Người nhận, tiêu đề, nội dung
        n.setType("WRITING_GRADED");n.setLink("/writing/feedback?id="+s.getId());notifications.save(n); // Loại, link, lưu DB
    }
}
