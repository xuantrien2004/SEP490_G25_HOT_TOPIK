// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Entity giao dịch Xu (dbo.coin_transactions)
import com.hottopik.entity.CoinTransaction;
// Entity người dùng
import com.hottopik.entity.User;
// Entity đề đã mở khóa bằng Xu (dbo.user_unlocked_exams)
import com.hottopik.entity.UserUnlockedExam;
// Entity đề thi
import com.hottopik.entity.exam.Exam;
// Enum loại đề (FULL / MINI)
import com.hottopik.entity.exam.ExamKind;
// Enum trạng thái đề
import com.hottopik.entity.exam.ExamStatus;
// Enum khung TOPIK I/II
import com.hottopik.entity.exam.Track;
// Repository giao dịch Xu
import com.hottopik.repository.CoinTransactionRepository;
// Repository người dùng
import com.hottopik.repository.UserRepository;
// Repository đề đã mở khóa
import com.hottopik.repository.UserUnlockedExamRepository;
// Repository đề thi
import com.hottopik.repository.exam.ExamRepository;
// Tiện ích đọc người dùng từ session
import com.hottopik.util.AuthHelper;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Lombok: tạo constructor cho các trường final
import lombok.RequiredArgsConstructor;
// Lombok: tạo biến log
import lombok.extern.slf4j.Slf4j;
// Lỗi vi phạm ràng buộc DB (trùng khóa)
import org.springframework.dao.DataIntegrityViolationException;
// Trang dữ liệu
import org.springframework.data.domain.Page;
// Cài đặt Page
import org.springframework.data.domain.PageImpl;
// Yêu cầu trang
import org.springframework.data.domain.PageRequest;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Ngày
import java.time.LocalDate;
// Ngày giờ
import java.time.LocalDateTime;
// List, Set, Objects, UUID...
import java.util.*;

// Service Xu: cộng Xu (thưởng, chống cộng trùng theo referenceKey), trừ Xu khi đổi lượt/mở đề,
// lịch sử giao dịch, đồng bộ số dư vào session.
// Dùng bởi PracticeService, LearnerExamService, WritingSubmissionService, QuestionReportService, LearnerController (trang Xu)
@Slf4j
@Service // Spring bean (service)
// Constructor tự sinh cho các trường final
@RequiredArgsConstructor
public class CoinService { // khai báo class CoinService

    // Giá đổi Xu
    // +1 lượt luyện tập theo dạng trong ngày
    public static final int COST_PRACTICE_SLOT = 20;
    // +1 lượt AI chấm Viết trong ngày
    public static final int COST_AI_WRITING_SLOT = 35;
    // +1 lượt Giáo viên chấm trong tuần (VIP)
    public static final int COST_MENTOR_REVIEW_SLOT = 100;
    // Mở khóa vĩnh viễn 1 đề Full Mock
    public static final int COST_UNLOCK_FULL_MOCK = 150;

    // Mức thưởng Xu tích lũy
    // Bài học đầu tiên trong ngày
    public static final int EARN_DAILY_ACTIVE = 5;
    // Hoàn thành bài Lộ trình
    public static final int EARN_PRACTICE_ROADMAP = 3;
    // Hoàn thành bài luyện tập tự do
    public static final int EARN_PRACTICE_FREE = 2;
    // Tối đa số lần thưởng luyện tập mỗi ngày
    public static final int DAILY_PRACTICE_EARN_CAP = 5;
    // Hoàn thành lần đầu đề Mini
    public static final int EARN_EXAM_MINI = 10;
    // Hoàn thành lần đầu đề Full
    public static final int EARN_EXAM_FULL = 25;
    // Luyện viết trong ngày
    public static final int EARN_WRITING_DAILY = 5;
    // Báo lỗi câu hỏi được chấp nhận
    public static final int EARN_REPORT_RESOLVED = 5;

    // Mã vật phẩm / nguồn Xu
    public static final String ITEM_PRACTICE_SLOT = "PRACTICE_SLOT";
    public static final String ITEM_AI_WRITING_SLOT = "AI_WRITING_SLOT"; // ITEM AI bài viết SLOT (khởi tạo: "AI_WRITING_SLOT")
    public static final String ITEM_MENTOR_REVIEW_SLOT = "MENTOR_REVIEW_SLOT"; // ITEM giáo viên đánh giá SLOT (khởi tạo: "MENTOR_REVIEW_SLOT")
    public static final String ITEM_UNLOCK_FULL_MOCK = "UNLOCK_FULL_MOCK"; // ITEM mở khóa FULL mẫu (khởi tạo: "UNLOCK_FULL_MOCK")

    // Repository người dùng (số dư Xu)
    private final UserRepository userRepository;
    // Repository giao dịch Xu
    private final CoinTransactionRepository transactionRepository;
    // Repository đề đã mở khóa
    private final UserUnlockedExamRepository unlockedExamRepository;
    // Repository đề thi
    private final ExamRepository examRepository;
    // Service hạn mức (cấp lượt thưởng)
    private final LearnerQuotaService quotaService;

    // Kết quả đổi Xu: số Xu đã trừ, số dư mới, thông báo
    public record RedeemResult(int spentCoins, int newBalance, String message) {}

    // ===== CỘNG XU (CHỐNG CỘNG TRÙNG) =====
    // Cộng Xu có bảo vệ chống cộng trùng theo referenceKey (vd "DAILY_ACTIVE:2026-12-08").
    // Trả về số Xu thực tế đã cộng (0 nếu đã nhận rồi hoặc không tìm thấy tài khoản).
    // [Luồng] Gọi từ: CoinService.earnDailyActiveReward() dòng 154, CoinService.earnPracticeReward() dòng 180, CoinService.earnExamReward() dòng 195, CoinService.earnWritingDailyReward() dòng 206, CoinService.earnReportReward() dòng 217, OperationService.compensateVip() dòng 281
    @Transactional
    public int earnCoins(Long userId, int amount, String itemCode, String referenceKey, String description) { // hàm earnCoins: earn xu (trả int)
        // Thiếu dữ liệu -> 0
        if (userId == null || amount <= 0 || referenceKey == null || referenceKey.isBlank()) {
            return 0; // trả 0
        }
        // Đã có giao dịch cùng referenceKey -> đã nhận rồi
        if (transactionRepository.existsByUserIdAndReferenceKey(userId, referenceKey)) { // → CoinTransactionRepository.existsByUserIdAndReferenceKey() dòng 15
            return 0; // trả 0
        }
        // Khóa dòng user (SELECT ... FOR UPDATE) để tránh cộng song song
        User user = userRepository.findForUpdate(userId).orElse(null); // → UserRepository.findForUpdate() dòng 28
        if (user == null) { // nếu user chưa có
            return 0; // trả 0
        }
        // Số dư mới = cũ + amount
        int current = user.getCoinBalance() != null ? user.getCoinBalance() : 0;
        int next = current + amount; // next = current + amount
        user.setCoinBalance(next); // gọi user.setCoinBalance()
        userRepository.save(user); // gọi userRepository.save()
        try { // bắt lỗi cho khối lệnh bên dưới
            // Ghi giao dịch EARN (unique theo user + referenceKey)
            transactionRepository.saveAndFlush(new CoinTransaction(
                    userId, amount, next, "EARN", itemCode, referenceKey, description)); // tiếp câu lệnh của dòng trên
        } catch (DataIntegrityViolationException dup) { // nếu gặp lỗi DataIntegrityViolationException
            // Concurrent request already inserted this idempotency key; revert local increment via rollback
            throw dup;
        }
        return amount; // trả amount
    }

    // ===== THƯỞNG BÀI HỌC ĐẦU TIÊN TRONG NGÀY (+5) =====
    // [Luồng] Gọi từ: LearnerExamService.finish() dòng 618, PracticeService.submit() dòng 456, WritingSubmissionService.submit() dòng 339
    @Transactional
    public int earnDailyActiveReward(Long userId) { // hàm earnDailyActiveReward: earn hằng ngày đang hoạt động Reward (trả int)
        LocalDate today = LocalDate.now(); // today = LocalDate.now()
        // referenceKey theo ngày -> mỗi ngày 1 lần
        return earnCoins(userId, EARN_DAILY_ACTIVE, "EARN_DAILY_ACTIVE", // → CoinService.earnCoins() dòng 118
                "DAILY_ACTIVE:" + today, "Thưởng hoàn thành bài học đầu tiên ngày " + today); // tiếp chuỗi của dòng trên
    }

    // ===== THƯỞNG HOÀN THÀNH LUYỆN TẬP (+3 Lộ trình / +2 tự do) =====
    // Gọi từ PracticeService khi nộp bài; tối đa 5 lần/ngày, cần trả lời ≥ 50% số câu
    @Transactional
    public int earnPracticeReward(Long userId, Long attemptId, boolean isRoadmap, int answeredCount, int totalCount) { // hàm earnPracticeReward: earn luyện tập Reward (trả int)
        if (userId == null || attemptId == null || totalCount <= 0) return 0; // nếu userId chưa có hoặc attemptId chưa có hoặc totalCount <= 0 -> dừng, trả kết quả
        // Chống farm: yêu cầu trả lời tối thiểu 50% số câu (làm tròn lên)
        if (answeredCount * 2 < totalCount) return 0;

        // Đếm số lần đã thưởng luyện tập hôm nay
        LocalDate today = LocalDate.now();
        LocalDateTime start = today.atStartOfDay(); // start = kết quả today.atStartOfDay()
        LocalDateTime end = today.atTime(23, 59, 59); // end = kết quả today.atTime()
        long earnedToday = transactionRepository.countByUserIdAndItemCodeAndCreatedAtBetween( // earnedToday = kết quả transactionRepository.countByUserIdAndItemCodeAndCreatedAtBetween() → CoinTransactionRepository.countByUserIdAndItemCodeAndCreatedAtBetween() dòng 21
                userId, "EARN_PRACTICE", start, end); // tiếp câu lệnh của dòng trên
        // Đủ 5 lần -> không thưởng
        if (earnedToday >= DAILY_PRACTICE_EARN_CAP) {
            return 0; // trả 0
        }
        // Mức thưởng và mô tả
        int reward = isRoadmap ? EARN_PRACTICE_ROADMAP : EARN_PRACTICE_FREE;
        String label = isRoadmap ? "Hoàn thành bài Lộ trình" : "Hoàn thành bài Luyện tập theo dạng"; // label = isRoadmap ? "Hoàn thành bài Lộ trình" : "Hoàn thà…
        // referenceKey theo lượt -> mỗi lượt 1 lần
        return earnCoins(userId, reward, "EARN_PRACTICE", // → CoinService.earnCoins() dòng 118
                "PRACTICE_ATTEMPT:" + attemptId, label + " (#" + attemptId + ")"); // tiếp chuỗi của dòng trên
    }

    // ===== THƯỞNG HOÀN THÀNH LẦN ĐẦU 1 ĐỀ (+25 Full / +10 Mini) =====
    // Gọi từ LearnerExamService khi nộp; cần làm ≥ 30% số câu
    @Transactional
    public int earnExamReward(Long userId, Exam exam, int answeredCount, int totalItems) { // hàm earnExamReward: earn đề thi Reward (trả int)
        if (userId == null || exam == null || exam.getId() == null) return 0; // nếu userId chưa có hoặc exam chưa có hoặc exam.getId() chưa có -> dừng, trả kết quả
        int total = Math.max(1, totalItems); // total = Math.max(1, totalItems)
        // Chống farm: yêu cầu làm tối thiểu 30% số câu của đề (hoặc ít nhất 1 câu viết nếu đề chỉ có viết)
        if (answeredCount * 10 < total * 3) return 0;
        boolean full = exam.getKind() == ExamKind.FULL; // full = kết quả exam.getKind()
        int reward = full ? EARN_EXAM_FULL : EARN_EXAM_MINI; // reward = full ? EARN_EXAM_FULL : EARN_EXAM_MINI
        // referenceKey theo đề -> chỉ lần đầu hoàn thành
        return earnCoins(userId, reward, "EARN_EXAM", // → CoinService.earnCoins() dòng 118
                "EXAM_FIRST_COMPLETE:" + exam.getId(), // tiếp chuỗi của dòng trên
                "Hoàn thành lần đầu đề thi: " + exam.getName()); // tiếp chuỗi của dòng trên
    }

    // ===== THƯỞNG LUYỆN VIẾT TRONG NGÀY (+5) =====
    // [Luồng] Gọi từ: WritingSubmissionService.submit() dòng 338
    @Transactional
    public int earnWritingDailyReward(Long userId) { // hàm earnWritingDailyReward: earn bài viết hằng ngày Reward (trả int)
        if (userId == null) return 0; // nếu userId chưa có -> dừng, trả kết quả
        LocalDate today = LocalDate.now(); // today = LocalDate.now()
        return earnCoins(userId, EARN_WRITING_DAILY, "EARN_WRITING", // trả earnCoins(userId, EARN_WRITING_DAILY, "EARN_WRITI… → CoinService.earnCoins() dòng 118
                "DAILY_WRITING:" + today, "Thưởng luyện viết ngày " + today); // tiếp chuỗi của dòng trên
    }

    // ===== THƯỞNG BÁO LỖI ĐƯỢC CHẤP NHẬN (+5) =====
    // Gọi từ QuestionReportService khi Content Manager giải quyết báo lỗi
    @Transactional
    public int earnReportReward(Long userId, Long reportId, String questionCode) { // hàm earnReportReward: earn báo lỗi Reward (trả int)
        if (userId == null || reportId == null) return 0; // nếu userId chưa có hoặc reportId chưa có -> dừng, trả kết quả
        // Nhãn câu hỏi trong mô tả
        String codeLabel = questionCode != null && !questionCode.isBlank() ? questionCode : ("báo lỗi #" + reportId);
        return earnCoins(userId, EARN_REPORT_RESOLVED, "EARN_REPORT", // trả earnCoins(userId, EARN_REPORT_RESOLVED, "EARN_REP… → CoinService.earnCoins() dòng 118
                "REPORT_RESOLVED:" + reportId, "Thưởng báo lỗi câu hỏi chính xác (" + codeLabel + ")"); // tiếp chuỗi của dòng trên
    }

    // ===== ĐỔI XU: +1 LƯỢT LUYỆN TẬP (-20) =====
    // Chỉ tài khoản thường (VIP đã không giới hạn)
    // [Luồng] Gọi từ: LearnerController.redeemCoin() dòng 819
    @Transactional
    public RedeemResult redeemPracticeSlot(UserDTO userDto) { // hàm redeemPracticeSlot: redeem luyện tập Slot (trả RedeemResult)
        // Phải đăng nhập
        requireLearner(userDto); // → CoinService.requireLearner() dòng 344
        if (userDto.isVip()) { // nếu userDto.isVip()
            throw new IllegalArgumentException("Tài khoản VIP đã được luyện tập không giới hạn."); // báo lỗi: Tài khoản VIP đã được luyện tập không giới hạn.
        }
        // Trừ Xu (deductCoins bên dưới)
        User user = deductCoins(userDto.getId(), COST_PRACTICE_SLOT, ITEM_PRACTICE_SLOT, // → CoinService.deductCoins() dòng 323
                "Đổi +1 lượt Luyện tập theo dạng trong ngày"); // tiếp chuỗi của dòng trên
        // Cấp thêm 1 lượt (LearnerQuotaService.grantBonusPractice)
        quotaService.grantBonusPractice(user.getId()); // → LearnerQuotaService.grantBonusPractice() dòng 290
        return new RedeemResult(COST_PRACTICE_SLOT, user.getCoinBalance(), // trả kết quả của user.getCoinBalance()
                "Đã đổi thành công +1 lượt Luyện tập theo dạng hôm nay (-" + COST_PRACTICE_SLOT + " Xu)!"); // tiếp chuỗi của dòng trên
    }

    // ===== ĐỔI XU: +1 LƯỢT AI CHẤM VIẾT (-35) =====
    // [Luồng] Gọi từ: LearnerController.redeemCoin() dòng 821
    @Transactional
    public RedeemResult redeemAiWritingSlot(UserDTO userDto) { // hàm redeemAiWritingSlot: redeem AI bài viết Slot (trả RedeemResult)
        requireLearner(userDto); // gọi hàm requireLearner() → CoinService.requireLearner() dòng 344
        User user = deductCoins(userDto.getId(), COST_AI_WRITING_SLOT, ITEM_AI_WRITING_SLOT, // user = kết quả userDto.getId() → CoinService.deductCoins() dòng 323
                "Đổi +1 lượt AI chấm bài Viết trong ngày"); // tiếp chuỗi của dòng trên
        // Cấp thêm 1 lượt AI chấm
        quotaService.grantBonusAiWriting(user.getId()); // → LearnerQuotaService.grantBonusAiWriting() dòng 302
        return new RedeemResult(COST_AI_WRITING_SLOT, user.getCoinBalance(), // trả kết quả của user.getCoinBalance()
                "Đã đổi thành công +1 lượt AI chấm Viết hôm nay (-" + COST_AI_WRITING_SLOT + " Xu)!"); // tiếp chuỗi của dòng trên
    }

    // ===== ĐỔI XU: +1 LƯỢT GIÁO VIÊN CHẤM (-100, CHỈ VIP) =====
    // [Luồng] Gọi từ: LearnerController.redeemCoin() dòng 823
    @Transactional
    public RedeemResult redeemMentorReviewSlot(UserDTO userDto) { // hàm redeemMentorReviewSlot: redeem giáo viên đánh giá Slot (trả RedeemResult)
        requireLearner(userDto); // gọi hàm requireLearner() → CoinService.requireLearner() dòng 344
        if (!userDto.isVip()) { // nếu !userDto.isVip()
            throw new IllegalArgumentException("Đổi lượt Mentor (Giáo viên) chấm chỉ áp dụng cho tài khoản VIP."); // báo lỗi: Đổi lượt Mentor (Giáo viên) chấm chỉ áp dụng cho …
        }
        User user = deductCoins(userDto.getId(), COST_MENTOR_REVIEW_SLOT, ITEM_MENTOR_REVIEW_SLOT, // user = kết quả userDto.getId() → CoinService.deductCoins() dòng 323
                "Đổi +1 lượt Mentor chấm bài Viết trong tuần"); // tiếp chuỗi của dòng trên
        // Cấp thêm 1 lượt Giáo viên chấm trong tuần
        quotaService.grantBonusTeacherReview(user.getId()); // → LearnerQuotaService.grantBonusTeacherReview() dòng 314
        return new RedeemResult(COST_MENTOR_REVIEW_SLOT, user.getCoinBalance(), // trả kết quả của user.getCoinBalance()
                "Đã đổi thành công +1 lượt Mentor chấm bài tuần này (-" + COST_MENTOR_REVIEW_SLOT + " Xu)!"); // tiếp chuỗi của dòng trên
    }

    // ===== ĐỔI XU: MỞ KHÓA VĨNH VIỄN 1 ĐỀ FULL MOCK (-150) =====
    // Chỉ tài khoản thường; đề phải là Full đang phát hành, không phải đề miễn phí mặc định, chưa mở trước đó
    // [Luồng] Gọi từ: LearnerController.redeemCoin() dòng 825
    @Transactional
    public RedeemResult redeemFullMockExam(UserDTO userDto, Long examId) { // hàm redeemFullMockExam: redeem Full mẫu đề thi (trả RedeemResult)
        requireLearner(userDto); // gọi hàm requireLearner() → CoinService.requireLearner() dòng 344
        if (userDto.isVip()) { // nếu userDto.isVip()
            throw new IllegalArgumentException("Tài khoản VIP đã mở khóa toàn bộ kho đề thi."); // báo lỗi: Tài khoản VIP đã mở khóa toàn bộ kho đề thi.
        }
        if (examId == null) { // nếu examId chưa có
            throw new IllegalArgumentException("Vui lòng chọn đề Full Mock muốn mở khóa."); // báo lỗi: Vui lòng chọn đề Full Mock muốn mở khóa.
        }
        // Đọc đề
        Exam exam = examRepository.findForComposerById(examId) // → ExamRepository.findForComposerById() dòng 38
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đề thi đã chọn.")); // không có thì báo lỗi
        // Đang phát hành (PUBLISHED, hoặc chờ lưu trữ vẫn còn hiển thị)
        boolean isPublished = exam.getStatus() == ExamStatus.PUBLISHED
                || (exam.getStatus() == ExamStatus.PENDING_APPROVAL && "ARCHIVE".equals(exam.getPendingAction())); // tiếp biểu thức của dòng trên
        if (!isPublished || exam.getKind() != ExamKind.FULL) { // nếu !isPublished hoặc exam.getKind() != ExamKind.FULL
            throw new IllegalArgumentException("Chỉ có thể dùng Xu để mở khóa đề Full Mock đang phát hành."); // báo lỗi: Chỉ có thể dùng Xu để mở khóa đề Full Mock đang p…
        }
        // Đề miễn phí mặc định của khung (findDefaultFreeMockExamId bên dưới)
        Long defaultFreeId = findDefaultFreeMockExamId(exam.getTrack()); // → CoinService.findDefaultFreeMockExamId() dòng 310
        if (Objects.equals(defaultFreeId, examId)) { // nếu Objects.equals(defaultFreeId, examId)
            throw new IllegalArgumentException("Đề này đã được mở miễn phí mặc định cho tài khoản của bạn."); // báo lỗi: Đề này đã được mở miễn phí mặc định cho tài khoản…
        }
        // Đã mở rồi
        if (unlockedExamRepository.existsByUserIdAndExamId(userDto.getId(), examId)) { // → UserUnlockedExamRepository.existsByUserIdAndExamId() dòng 17
            throw new IllegalArgumentException("Bạn đã mở khóa đề \"" + exam.getName() + "\" trước đó rồi."); // báo lỗi: Bạn đã mở khóa đề \"
        }

        // Trừ Xu và lưu bản ghi mở khóa
        User user = deductCoins(userDto.getId(), COST_UNLOCK_FULL_MOCK, ITEM_UNLOCK_FULL_MOCK, // → CoinService.deductCoins() dòng 323
                "Mở khóa vĩnh viễn đề Full Mock: " + exam.getName()); // tiếp chuỗi của dòng trên
        unlockedExamRepository.save(new UserUnlockedExam(user.getId(), examId, COST_UNLOCK_FULL_MOCK)); // gọi unlockedExamRepository.save()
        return new RedeemResult(COST_UNLOCK_FULL_MOCK, user.getCoinBalance(), // trả kết quả của user.getCoinBalance()
                "Đã mở khóa thành công đề \"" + exam.getName() + "\" (-" + COST_UNLOCK_FULL_MOCK + " Xu)!"); // tiếp chuỗi của dòng trên
    }

    // Hàm phụ: id đề Full đang phát hành đầu tiên của khung trong thư viện (= đề miễn phí mặc định)
    // [Luồng] Gọi từ: CoinService.redeemFullMockExam() dòng 291
    private Long findDefaultFreeMockExamId(Track track) {
        for (Exam listed : examRepository.findAllForLibrary()) { // duyệt từng listed trong examRepository.findAllForLibrary( → ExamRepository.findAllForLibrary() dòng 29
            boolean pub = listed.getStatus() == ExamStatus.PUBLISHED // pub = kết quả listed.getStatus()
                    || (listed.getStatus() == ExamStatus.PENDING_APPROVAL && "ARCHIVE".equals(listed.getPendingAction())); // tiếp biểu thức của dòng trên
            if (pub && listed.getKind() == ExamKind.FULL && listed.getTrack() == track) { // nếu pub và listed.getKind() == ExamKind.FULL và listed.getTrack() == track
                return listed.getId(); // trả kết quả của listed.getId()
            }
        }
        return null; // trả null
    }

    // Hàm phụ: trừ Xu (khóa dòng user), không đủ -> lỗi; ghi giao dịch REDEEM
    // [Luồng] Gọi từ: CoinService.redeemPracticeSlot() dòng 232, CoinService.redeemAiWritingSlot() dòng 245, CoinService.redeemMentorReviewSlot() dòng 261, CoinService.redeemFullMockExam() dòng 301
    private User deductCoins(Long userId, int cost, String itemCode, String description) {
        // Khóa dòng user
        User user = userRepository.findForUpdate(userId) // → UserRepository.findForUpdate() dòng 28
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản học viên.")); // không có thì báo lỗi
        int current = user.getCoinBalance() != null ? user.getCoinBalance() : 0; // current = kết quả user.getCoinBalance()
        // Không đủ Xu
        if (current < cost) {
            throw new IllegalArgumentException("Số dư Xu không đủ (hiện có " + current + " Xu, cần " + cost + " Xu)."); // báo lỗi: Số dư Xu không đủ (hiện có
        }
        // Số dư mới
        int next = current - cost;
        user.setCoinBalance(next); // gọi user.setCoinBalance()
        userRepository.save(user); // gọi userRepository.save()
        // Giao dịch REDEEM (số âm), referenceKey ngẫu nhiên
        transactionRepository.save(new CoinTransaction(
                userId, -cost, next, "REDEEM", itemCode, "REDEEM:" + UUID.randomUUID(), description)); // tiếp câu lệnh của dòng trên
        return user; // trả user
    }

    // Hàm phụ: bắt buộc đăng nhập
    // [Luồng] Gọi từ: CoinService.redeemPracticeSlot() dòng 227, CoinService.redeemAiWritingSlot() dòng 244, CoinService.redeemMentorReviewSlot() dòng 257, CoinService.redeemFullMockExam() dòng 274
    private static void requireLearner(UserDTO userDto) {
        if (userDto == null || userDto.getId() == null) { // nếu userDto chưa có hoặc userDto.getId() chưa có
            throw new IllegalArgumentException("Vui lòng đăng nhập để sử dụng Xu."); // báo lỗi: Vui lòng đăng nhập để sử dụng Xu.
        }
    }

    // ===== SỐ DƯ XU HIỆN TẠI =====
    // [Luồng] Gọi từ: LearnerController.coins() dòng 714
    @Transactional(readOnly = true)
    public int getBalance(Long userId) { // hàm getBalance: lấy Balance (trả int)
        if (userId == null) return 0; // nếu userId chưa có -> dừng, trả kết quả
        return userRepository.findById(userId) // trả kết quả của userRepository.findById()
                .map(u -> u.getCoinBalance() != null ? u.getCoinBalance() : 0) // chuyển đổi từng phần tử
                .orElse(0); // không có thì dùng giá trị mặc định
    }

    // ===== LỊCH SỬ GIAO DỊCH XU (MỚI NHẤT TRƯỚC) =====
    // [Luồng] Gọi từ: CoinService.getTransactionsPage() dòng 373
    @Transactional(readOnly = true)
    public List<CoinTransaction> getTransactions(Long userId) { // hàm getTransactions: lấy Transactions (trả List<CoinTransaction>)
        if (userId == null) return List.of(); // nếu userId chưa có -> dừng, trả kết quả
        return transactionRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId); // trả kết quả của transactionRepository.findByUserIdOrderByCreatedAtDescIdDesc() → CoinTransactionRepository.findByUserIdOrderByCreatedAtDescIdDesc() dòng 18
    }

    // ===== LỊCH SỬ GIAO DỊCH XU THEO TRANG =====
    // Cắt danh sách trong bộ nhớ thành Page (trang Xu của học viên)
    // [Luồng] Gọi từ: LearnerController.coins() dòng 782
    @Transactional(readOnly = true)
    public Page<CoinTransaction> getTransactionsPage(Long userId, int page, int size) { // hàm getTransactionsPage: lấy Transactions trang (trả Page<CoinTransaction>)
        List<CoinTransaction> all = getTransactions(userId); // all = getTransactions(userId) → CoinService.getTransactions() dòng 363
        int total = all.size(); // total = kết quả all.size()
        int totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / size); // totalPages = total == 0 ? 1 : (int) Math.ceil((double) total /…
        int safePage = Math.max(0, Math.min(page, totalPages - 1)); // safePage = Math.max(0, Math.min(page, totalPages - 1))
        int from = Math.min(safePage * size, total); // from = Math.min(safePage * size, total)
        int to = Math.min(from + size, total); // to = Math.min(from + size, total)
        List<CoinTransaction> slice = total == 0 ? List.of() : all.subList(from, to); // slice = kết quả all.subList()
        return new PageImpl<>(slice, PageRequest.of(safePage, size), total); // trả new PageImpl<>(slice, PageRequest.of(safePage, si…
    }

    // ===== TẬP ID ĐỀ ĐÃ MỞ KHÓA BẰNG XU =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public Set<Long> getUnlockedExamIds(Long userId) { // hàm getUnlockedExamIds: lấy Unlocked đề thi Ids (trả Set<Long>)
        if (userId == null) return Set.of(); // nếu userId chưa có -> dừng, trả kết quả
        return unlockedExamRepository.findExamIdsByUserId(userId); // trả kết quả của unlockedExamRepository.findExamIdsByUserId() → UserUnlockedExamRepository.findExamIdsByUserId() dòng 25
    }

    // ===== ĐỒNG BỘ SỐ DƯ XU VÀO SESSION =====
    // Đọc số dư mới nhất từ DB rồi ghi lại UserDTO vào session (để header hiển thị đúng)
    // [Luồng] Gọi từ: LearnerController.profile() dòng 218, LearnerController.coins() dòng 708, LearnerController.redeemCoin() dòng 830, LearnerExamController.finish() dòng 195, LearnerExamController.sendTeacher() dòng 230, PracticeController.submitPractice() dòng 686
    @Transactional(readOnly = true)
    public void syncSessionBalance(HttpSession session) { // hàm syncSessionBalance: đồng bộ phiên Balance
        if (session == null) return; // nếu session chưa có -> dừng, trả kết quả
        UserDTO user = AuthHelper.getLoggedInUser(session); // user = AuthHelper.getLoggedInUser(session) → AuthHelper.getLoggedInUser() dòng 16
        if (user == null || user.getId() == null) return; // nếu user chưa có hoặc user.getId() chưa có -> dừng, trả kết quả
        userRepository.findById(user.getId()).ifPresent(dbUser -> { // gọi userRepository.findById()
            user.setCoinBalance(dbUser.getCoinBalance() != null ? dbUser.getCoinBalance() : 0); // gọi user.setCoinBalance()
            session.setAttribute(AuthHelper.SESSION_KEY, user); // gọi session.setAttribute()
        });
    }
}
