// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Nút JSON
import com.fasterxml.jackson.databind.JsonNode;
// Đọc/ghi JSON
import com.fasterxml.jackson.databind.ObjectMapper;
// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity hạn mức theo ngày (dbo.user_daily_quotas)
import com.hottopik.entity.UserDailyQuota;
// Entity bài Viết đã nộp
import com.hottopik.entity.WritingSubmission;
// Entity đề thi
import com.hottopik.entity.exam.Exam;
// Enum loại đề
import com.hottopik.entity.exam.ExamKind;
// Enum khung TOPIK
import com.hottopik.entity.exam.Track;
// Repository hạn mức theo ngày
import com.hottopik.repository.UserDailyQuotaRepository;
// Repository bài Viết đã nộp
import com.hottopik.repository.WritingSubmissionRepository;
// Lombok: tạo constructor cho các trường final
import lombok.RequiredArgsConstructor;
// Lombok: tạo biến log
import lombok.extern.slf4j.Slf4j;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Thứ trong tuần
import java.time.DayOfWeek;
// Ngày
import java.time.LocalDate;
// Ngày giờ
import java.time.LocalDateTime;
// Định dạng ngày giờ
import java.time.format.DateTimeFormatter;
// Tìm thứ Hai / Chủ nhật của tuần
import java.time.temporal.TemporalAdjusters;
// Kiểu danh sách
import java.util.List;
// So sánh an toàn null
import java.util.Objects;
// Giá trị có thể rỗng
import java.util.Optional;

// Service hạn mức của học viên: lượt luyện tập/ngày, lượt AI chấm Viết/ngày, lượt gửi Giáo viên/tuần,
// quyền làm đề Full Mock miễn phí. Lượt thưởng (đổi bằng Xu) cộng thêm vào hạn mức.
// Dùng bởi PracticeService, WritingSubmissionService, LearnerExamService, CoinService và các controller học viên
@Slf4j
@Service // Spring bean (service)
// Constructor tự sinh cho các trường final
@RequiredArgsConstructor
public class LearnerQuotaService { // khai báo class LearnerQuotaService

    // Repository hạn mức theo ngày
    private final UserDailyQuotaRepository dailyQuotaRepository;
    // Repository bài Viết đã nộp (đếm lượt gửi Giáo viên)
    private final WritingSubmissionRepository writingSubmissionRepository;
    // Đọc JSON payload bài Viết
    private final ObjectMapper json;

    // Repository đề đã mở khóa bằng Xu (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hottopik.repository.UserUnlockedExamRepository unlockedExamRepository; // repo unlocked đề thi

    // Tài khoản thường: 3 lượt luyện tập / ngày
    public static final int FREE_DAILY_PRACTICE_LIMIT = 3;
    // Tài khoản thường: 2 lượt AI chấm Viết / ngày
    public static final int FREE_DAILY_AI_WRITING_LIMIT = 2;
    // VIP: 20 lượt AI chấm Viết / ngày
    public static final int VIP_DAILY_AI_WRITING_LIMIT = 20;
    // VIP: 2 bài gửi Giáo viên / tuần
    public static final int VIP_WEEKLY_TEACHER_REVIEW_LIMIT = 2;

    // Định dạng submittedAt trong payload bài Viết
    private static final DateTimeFormatter FMT_SUBMITTED = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Thông tin hạn mức luyện tập: VIP, giới hạn, đã dùng, còn lại, được làm không, thông báo
    public record PracticeQuotaInfo(
            boolean isVip, // isVip = VIP
            int dailyLimit, // dailyLimit = hằng ngày Limit
            int usedCount, // usedCount = số lượng đã dùng
            int remainingCount, // remainingCount = remaining đếm
            boolean canPractice, // canPractice = được phép luyện tập
            String message // tiếp câu lệnh của dòng trên
    ) {} // tiếp câu lệnh của dòng trên

    // Thông tin hạn mức AI chấm Viết: thêm cờ câu này có được chấm không
    public record AiWritingQuotaInfo(
            boolean isVip, // isVip = VIP
            int dailyLimit, // dailyLimit = hằng ngày Limit
            int usedCount, // usedCount = số lượng đã dùng
            int remainingCount, // remainingCount = remaining đếm
            boolean isQuestionAllowed, // isQuestionAllowed = là câu hỏi Allowed
            boolean canGrade, // canGrade = được phép chấm
            String message // tiếp câu lệnh của dòng trên
    ) {} // tiếp câu lệnh của dòng trên

    // Thông tin hạn mức gửi Giáo viên trong tuần
    public record TeacherReviewQuotaInfo(
            boolean isVip, // isVip = VIP
            int weeklyLimit, // weeklyLimit = weekly Limit
            int usedCount, // usedCount = số lượng đã dùng
            int remainingCount, // remainingCount = remaining đếm
            boolean canSubmit, // canSubmit = được phép gửi
            String message // tiếp câu lệnh của dòng trên
    ) {} // tiếp câu lệnh của dòng trên

    // ===== LẤY HOẶC TẠO DÒNG HẠN MỨC CỦA 1 NGÀY =====
    // [Luồng] Gọi từ: LearnerQuotaService.consumePracticeQuota() dòng 174, LearnerQuotaService.consumeAiWritingQuota() dòng 228, LearnerQuotaService.grantBonusPractice() dòng 292, LearnerQuotaService.grantBonusAiWriting() dòng 304, LearnerQuotaService.grantBonusTeacherReview() dòng 316
    @Transactional
    public UserDailyQuota getOrCreateDailyQuota(Long userId, LocalDate date) { // hàm getOrCreateDailyQuota: lấy Or tạo hằng ngày hạn mức (trả UserDailyQuota)
        if (userId == null) return null; // nếu userId chưa có -> dừng, trả kết quả
        if (date == null) date = LocalDate.now(); // nếu date chưa có
        // Đã có dòng (user, ngày) -> trả về
        Optional<UserDailyQuota> existing = dailyQuotaRepository.findByUserIdAndUsageDate(userId, date); // → UserDailyQuotaRepository.findByUserIdAndUsageDate() dòng 17
        if (existing.isPresent()) { // nếu existing.isPresent()
            return existing.get(); // trả kết quả của existing.get()
        }
        // Chưa có -> tạo mới (các bộ đếm = 0)
        UserDailyQuota created = new UserDailyQuota(userId, date);
        try { // bắt lỗi cho khối lệnh bên dưới
            return dailyQuotaRepository.save(created); // trả kết quả của dailyQuotaRepository.save()
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Concurrent insert protection
            return dailyQuotaRepository.findByUserIdAndUsageDate(userId, date).orElse(created); // → UserDailyQuotaRepository.findByUserIdAndUsageDate() dòng 17
        }
    }

    // ===== HẠN MỨC LUYỆN TẬP =====
    // - Free: Tối đa 3 lần / ngày (tính chung Roadmap, Hôm nay, Luyện tập) + lượt thưởng.
    // - VIP: Không giới hạn.
    // [Luồng] Gọi từ: LearnerController.today() dòng 134, LearnerController.coins() dòng 741, PracticeController.practiceIndex() dòng 166, PracticeController.preparePractice() dòng 243, PracticeController.startPractice() dòng 316
    @Transactional(readOnly = true)
    public PracticeQuotaInfo getPracticeQuota(UserDTO user) { // hàm getPracticeQuota: lấy luyện tập hạn mức (trả PracticeQuotaInfo)
        // Chưa đăng nhập -> trả mặc định (được làm)
        if (user == null || user.getId() == null) {
            return new PracticeQuotaInfo(false, FREE_DAILY_PRACTICE_LIMIT, 0, FREE_DAILY_PRACTICE_LIMIT, true, ""); // trả new PracticeQuotaInfo(false, FREE_DAILY_PRACTICE_…
        }
        boolean isVip = user.isVip(); // isVip = kết quả user.isVip()
        // VIP -> không giới hạn
        if (isVip) {
            return new PracticeQuotaInfo(true, Integer.MAX_VALUE, 0, 999, true, "Không giới hạn"); // trả new PracticeQuotaInfo(true, Integer.MAX_VALUE, 0,…
        }
        // Dòng hạn mức hôm nay
        LocalDate today = LocalDate.now();
        Optional<UserDailyQuota> todayOpt = dailyQuotaRepository.findByUserIdAndUsageDate(user.getId(), today); // todayOpt = kết quả dailyQuotaRepository.findByUserIdAndUsageDate() → UserDailyQuotaRepository.findByUserIdAndUsageDate() dòng 17
        // Đã dùng và lượt thưởng
        int used = todayOpt.map(UserDailyQuota::getPracticeCount).orElse(0);
        int bonus = todayOpt.map(UserDailyQuota::getBonusPracticeCount).orElse(0); // bonus = kết quả todayOpt.map()
        // Giới hạn thực = 3 + thưởng
        int effectiveLimit = FREE_DAILY_PRACTICE_LIMIT + Math.max(0, bonus);
        int remaining = Math.max(0, effectiveLimit - used); // remaining = Math.max(0, effectiveLimit - used)
        boolean canPractice = remaining > 0; // canPractice = remaining > 0
        // Thông báo
        String msg = canPractice
                ? "Còn " + remaining + "/" + effectiveLimit + " lượt luyện tập hôm nay" // tiếp biểu thức của dòng trên
                : "Bạn đã sử dụng hết " + effectiveLimit + " lượt luyện tập hôm nay. Hãy đổi thêm lượt bằng Xu hoặc nâng cấp VIP để luyện tập không giới hạn!"; // tiếp biểu thức của dòng trên
        return new PracticeQuotaInfo(false, effectiveLimit, used, remaining, canPractice, msg); // trả new PracticeQuotaInfo(false, effectiveLimit, used…
    }

    // ===== TRỪ 1 LƯỢT LUYỆN TẬP =====
    // Chỉ ghi nhận khi người dùng không phải VIP. Gọi từ PracticeService khi bắt đầu bài
    @Transactional
    public void consumePracticeQuota(UserDTO user) { // hàm consumePracticeQuota: consume luyện tập hạn mức
        if (user == null || user.getId() == null || user.isVip()) { // nếu user chưa có hoặc user.getId() chưa có hoặc user.isVip()
            return; // kết thúc hàm
        }
        LocalDate today = LocalDate.now(); // today = LocalDate.now()
        UserDailyQuota quota = getOrCreateDailyQuota(user.getId(), today); // quota = kết quả user.getId() → LearnerQuotaService.getOrCreateDailyQuota() dòng 116
        if (quota != null) { // nếu quota có giá trị
            // practice_count + 1
            quota.setPracticeCount(quota.getPracticeCount() + 1);
            dailyQuotaRepository.save(quota); // gọi dailyQuotaRepository.save()
        }
    }

    // ===== HẠN MỨC AI CHẤM VIẾT =====
    // - Free: 2 lượt / ngày (CHỈ áp dụng cho câu 51, 52; câu 53, 54 bị khóa yêu cầu VIP).
    // - VIP: 20 lượt / ngày (chấm tất cả câu 51, 52, 53, 54).
    // [Luồng] Gọi từ: LearnerController.coins() dòng 743, WritingController.writing() dòng 104, WritingController.regradeAi() dòng 484, WritingSubmissionService.submitExamWithAi() dòng 166, WritingSubmissionService.submit() dòng 307
    @Transactional(readOnly = true)
    public AiWritingQuotaInfo getAiWritingQuota(UserDTO user, int questionNo) { // hàm getAiWritingQuota: lấy AI bài viết hạn mức (trả AiWritingQuotaInfo)
        boolean isVip = user != null && user.isVip(); // isVip = kết quả user.isVip()
        // Giới hạn gốc
        int baseLimit = isVip ? VIP_DAILY_AI_WRITING_LIMIT : FREE_DAILY_AI_WRITING_LIMIT;
        // Câu được phép chấm (thường chỉ 51–52)
        boolean questionAllowed = isVip || (questionNo <= 52);

        // Chưa đăng nhập -> mặc định
        if (user == null || user.getId() == null) {
            return new AiWritingQuotaInfo(isVip, baseLimit, 0, baseLimit, questionAllowed, questionAllowed, ""); // trả new AiWritingQuotaInfo(isVip, baseLimit, 0, baseL…
        }

        // Dòng hạn mức hôm nay: đã dùng + lượt thưởng
        LocalDate today = LocalDate.now();
        Optional<UserDailyQuota> todayOpt = dailyQuotaRepository.findByUserIdAndUsageDate(user.getId(), today); // todayOpt = kết quả dailyQuotaRepository.findByUserIdAndUsageDate() → UserDailyQuotaRepository.findByUserIdAndUsageDate() dòng 17
        int used = todayOpt.map(UserDailyQuota::getAiWritingCount).orElse(0); // used = kết quả todayOpt.map()
        int bonus = todayOpt.map(UserDailyQuota::getBonusAiWritingCount).orElse(0); // bonus = kết quả todayOpt.map()
        int limit = baseLimit + Math.max(0, bonus); // limit = baseLimit + Math.max(0, bonus)
        int remaining = Math.max(0, limit - used); // remaining = Math.max(0, limit - used)

        // Câu 53–54 với tài khoản thường -> khóa
        if (!questionAllowed) {
            return new AiWritingQuotaInfo(false, limit, used, remaining, false, false, // trả new AiWritingQuotaInfo(false, limit, used, remain…
                    "Luyện viết và chấm AI câu " + questionNo + " là quyền lợi dành riêng cho học viên VIP."); // tiếp chuỗi của dòng trên
        }

        boolean canGrade = remaining > 0; // canGrade = remaining > 0
        String msg = canGrade // msg = canGrade
                ? "Còn " + remaining + "/" + limit + " lượt AI chấm hôm nay" // tiếp biểu thức của dòng trên
                : "Bạn đã sử dụng hết " + limit + " lượt AI chấm hôm nay."; // tiếp biểu thức của dòng trên
        return new AiWritingQuotaInfo(isVip, limit, used, remaining, true, canGrade, msg); // trả new AiWritingQuotaInfo(isVip, limit, used, remain…
    }

    // ===== TRỪ 1 LƯỢT AI CHẤM VIẾT =====
    // Gọi từ WritingSubmissionService sau khi AI chấm xong
    @Transactional
    public void consumeAiWritingQuota(UserDTO user) { // hàm consumeAiWritingQuota: consume AI bài viết hạn mức
        if (user == null || user.getId() == null) { // nếu user chưa có hoặc user.getId() chưa có
            return; // kết thúc hàm
        }
        LocalDate today = LocalDate.now(); // today = LocalDate.now()
        UserDailyQuota quota = getOrCreateDailyQuota(user.getId(), today); // quota = kết quả user.getId() → LearnerQuotaService.getOrCreateDailyQuota() dòng 116
        if (quota != null) { // nếu quota có giá trị
            // ai_writing_count + 1
            quota.setAiWritingCount(quota.getAiWritingCount() + 1);
            dailyQuotaRepository.save(quota); // gọi dailyQuotaRepository.save()
        }
    }

    // ===== HẠN MỨC GỬI GIÁO VIÊN CHẤM =====
    // - Free: 0 bài (vô hiệu hóa nút gửi, yêu cầu nâng cấp VIP).
    // - VIP: 2 bài / tuần (tính từ Thứ 2 đến Chủ nhật) + lượt thưởng trong tuần.
    // [Luồng] Gọi từ: LearnerController.coins() dòng 745, WritingController.writing() dòng 106, WritingController.submit() dòng 429, WritingController.sendTeacher() dòng 520, WritingSubmissionService.submitExam() dòng 115, WritingSubmissionService.submitExamToTeacherOrAi() dòng 144 … (+2 nơi khác)
    @Transactional(readOnly = true)
    public TeacherReviewQuotaInfo getTeacherReviewQuota(UserDTO user) { // hàm getTeacherReviewQuota: lấy giáo viên đánh giá hạn mức (trả TeacherReviewQuotaInfo)
        // Không phải VIP -> khóa
        if (user == null || !user.isVip()) {
            return new TeacherReviewQuotaInfo(false, 0, 0, 0, false, // trả new TeacherReviewQuotaInfo(false, 0, 0, 0, false,
                    "Gửi bài cho Giáo viên chấm là quyền lợi dành riêng cho học viên VIP."); // tiếp chuỗi của dòng trên
        }

        // Khoảng tuần hiện tại: thứ Hai 00:00 -> Chủ nhật 23:59:59
        LocalDate now = LocalDate.now();
        LocalDate monday = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); // monday = kết quả now.with()
        LocalDate sunday = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)); // sunday = kết quả now.with()
        LocalDateTime startOfWeek = monday.atStartOfDay(); // startOfWeek = kết quả monday.atStartOfDay()
        LocalDateTime endOfWeek = sunday.atTime(23, 59, 59); // endOfWeek = kết quả sunday.atTime()

        // Mọi bài Viết của học viên
        List<WritingSubmission> list = writingSubmissionRepository.findByLearnerId(user.getId()); // → WritingSubmissionRepository.findByLearnerId() dòng 16
        int usedThisWeek = 0; // usedThisWeek = 0

        for (WritingSubmission sub : list) { // duyệt từng sub trong list
            // Bỏ qua bài nháp / chưa gửi Giáo viên
            if ("draft".equalsIgnoreCase(sub.getStatus()) || "submitted".equalsIgnoreCase(sub.getStatus())) {
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            // Parse submittedAt from payload
            LocalDateTime subTime = extractSubmittedAt(sub.getPayload()); // → LearnerQuotaService.extractSubmittedAt() dòng 351
            // Gửi trong tuần này -> đếm
            if (subTime != null && !subTime.isBefore(startOfWeek) && !subTime.isAfter(endOfWeek)) {
                usedThisWeek++; // cập nhật usedThisWeek
            }
        }

        // Tổng lượt thưởng Giáo viên trong các ngày của tuần
        int weeklyBonus = dailyQuotaRepository.findByUserIdAndUsageDateBetween(user.getId(), monday, sunday).stream() // → UserDailyQuotaRepository.findByUserIdAndUsageDateBetween() dòng 20
                .mapToInt(q -> Math.max(0, q.getBonusTeacherReviewCount())) // lấy giá trị số
                .sum(); // tính tổng
        // Giới hạn thực = 2 + thưởng
        int effectiveWeeklyLimit = VIP_WEEKLY_TEACHER_REVIEW_LIMIT + weeklyBonus;
        int remaining = Math.max(0, effectiveWeeklyLimit - usedThisWeek); // remaining = Math.max(0, effectiveWeeklyLimit - usedThisWeek)
        boolean canSubmit = remaining > 0; // canSubmit = remaining > 0
        String msg = canSubmit // msg = canSubmit
                ? "Còn " + remaining + "/" + effectiveWeeklyLimit + " bài gửi Giáo viên trong tuần này" // tiếp biểu thức của dòng trên
                : "Bạn đã sử dụng hết hạn mức " + effectiveWeeklyLimit + " bài gửi Giáo viên tuần này (hoặc dùng Xu để đổi thêm lượt)."; // tiếp biểu thức của dòng trên

        return new TeacherReviewQuotaInfo(true, effectiveWeeklyLimit, usedThisWeek, remaining, canSubmit, msg); // trả new TeacherReviewQuotaInfo(true, effectiveWeeklyL…
    }

    // ===== CẤP THÊM 1 LƯỢT LUYỆN TẬP HÔM NAY (đổi Xu, CoinService gọi) =====
    // [Luồng] Gọi từ: CoinService.redeemPracticeSlot() dòng 235
    @Transactional
    public void grantBonusPractice(Long userId) { // hàm grantBonusPractice: luyện tập thưởng cấp
        if (userId == null) return; // nếu userId chưa có -> dừng, trả kết quả
        UserDailyQuota quota = getOrCreateDailyQuota(userId, LocalDate.now()); // quota = getOrCreateDailyQuota(userId, LocalDate.now()) → LearnerQuotaService.getOrCreateDailyQuota() dòng 116
        if (quota != null) { // nếu quota có giá trị
            quota.setBonusPracticeCount(quota.getBonusPracticeCount() + 1); // gọi quota.setBonusPracticeCount()
            dailyQuotaRepository.save(quota); // gọi dailyQuotaRepository.save()
        }
    }

    // ===== CẤP THÊM 1 LƯỢT AI CHẤM HÔM NAY (đổi Xu) =====
    // [Luồng] Gọi từ: CoinService.redeemAiWritingSlot() dòng 248
    @Transactional
    public void grantBonusAiWriting(Long userId) { // hàm grantBonusAiWriting: bài viết AI thưởng cấp
        if (userId == null) return; // nếu userId chưa có -> dừng, trả kết quả
        UserDailyQuota quota = getOrCreateDailyQuota(userId, LocalDate.now()); // quota = getOrCreateDailyQuota(userId, LocalDate.now()) → LearnerQuotaService.getOrCreateDailyQuota() dòng 116
        if (quota != null) { // nếu quota có giá trị
            quota.setBonusAiWritingCount(quota.getBonusAiWritingCount() + 1); // gọi quota.setBonusAiWritingCount()
            dailyQuotaRepository.save(quota); // gọi dailyQuotaRepository.save()
        }
    }

    // ===== CẤP THÊM 1 LƯỢT GIÁO VIÊN CHẤM (ghi vào dòng hôm nay, tính cho cả tuần) =====
    // [Luồng] Gọi từ: CoinService.redeemMentorReviewSlot() dòng 264
    @Transactional
    public void grantBonusTeacherReview(Long userId) { // hàm grantBonusTeacherReview: xem xét giáo viên thưởng cấp
        if (userId == null) return; // nếu userId chưa có -> dừng, trả kết quả
        UserDailyQuota quota = getOrCreateDailyQuota(userId, LocalDate.now()); // quota = getOrCreateDailyQuota(userId, LocalDate.now()) → LearnerQuotaService.getOrCreateDailyQuota() dòng 116
        if (quota != null) { // nếu quota có giá trị
            quota.setBonusTeacherReviewCount(quota.getBonusTeacherReviewCount() + 1); // gọi quota.setBonusTeacherReviewCount()
            dailyQuotaRepository.save(quota); // gọi dailyQuotaRepository.save()
        }
    }

    // ===== ĐỀ CÓ ĐƯỢC LÀM KHÔNG =====
    // - Free: Chỉ được làm 1 đề Full Mock TOPIK I và 1 đề Full Mock TOPIK II (đề đầu tiên của khung), hoặc đề đã mở bằng Xu.
    // - VIP: Được làm tất cả.
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public boolean isExamAllowed(UserDTO user, Exam exam, List<Exam> fullMockListForTrack) {
        // VIP -> được
        if (user != null && user.isVip()) {
            return true; // trả true
        }
        // Không phải đề Full -> không
        if (exam == null || exam.getKind() != ExamKind.FULL) {
            return false; // trả false
        }
        // Đã mở bằng Xu -> được
        if (user != null && user.getId() != null && unlockedExamRepository != null
                && unlockedExamRepository.existsByUserIdAndExamId(user.getId(), exam.getId())) { // tiếp biểu thức của dòng trên → UserUnlockedExamRepository.existsByUserIdAndExamId() dòng 17
            return true; // trả true
        }
        if (fullMockListForTrack == null || fullMockListForTrack.isEmpty()) { // nếu fullMockListForTrack chưa có hoặc fullMockListForTrack rỗng
            return false; // trả false
        }
        // Cho phép đề Full Mock đầu tiên trong danh sách của track tương ứng
        Long allowedFreeExamId = fullMockListForTrack.get(0).getId();
        return Objects.equals(exam.getId(), allowedFreeExamId); // trả kết quả của exam.getId()
    }

    // Hàm phụ: đọc "submittedAt" (dd/MM/yyyy HH:mm) trong JSON payload bài Viết; lỗi -> null
    // [Luồng] Gọi từ: LearnerQuotaService.getTeacherReviewQuota() dòng 265
    private LocalDateTime extractSubmittedAt(String payload) {
        if (payload == null || payload.isBlank()) return null; // nếu payload chưa có hoặc payload trống -> dừng, trả kết quả
        try { // bắt lỗi cho khối lệnh bên dưới
            JsonNode node = json.readTree(payload); // node = kết quả json.readTree()
            String submittedAtStr = node.path("submittedAt").asText(null); // submittedAtStr = kết quả node.path()
            if (submittedAtStr != null && !submittedAtStr.isBlank()) { // nếu submittedAtStr có giá trị và !submittedAtStr trống
                return LocalDateTime.parse(submittedAtStr, FMT_SUBMITTED); // trả LocalDateTime.parse(submittedAtStr, FMT_SUBMITTED)
            }
        } catch (Exception ignored) {} // nếu gặp lỗi Exception
        return null; // trả null
    }
}
