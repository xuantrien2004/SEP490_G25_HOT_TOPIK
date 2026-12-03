package com.hottopik.service;

import com.hottopik.dto.UserDTO;
import com.hottopik.entity.CoinTransaction;
import com.hottopik.entity.User;
import com.hottopik.entity.UserUnlockedExam;
import com.hottopik.entity.exam.Exam;
import com.hottopik.entity.exam.ExamKind;
import com.hottopik.entity.exam.ExamStatus;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.CoinTransactionRepository;
import com.hottopik.repository.UserRepository;
import com.hottopik.repository.UserUnlockedExamRepository;
import com.hottopik.repository.exam.ExamRepository;
import com.hottopik.util.AuthHelper;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.WeekFields;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class CoinService {

    // Giá đổi Xu
    public static final int COST_PRACTICE_SLOT = 20;
    public static final int COST_AI_WRITING_SLOT = 35;
    public static final int COST_MENTOR_REVIEW_SLOT = 100;
    public static final int COST_UNLOCK_FULL_MOCK = 150;

    // Mức thưởng Xu tích lũy
    public static final int EARN_DAILY_ACTIVE = 5;
    public static final int EARN_PRACTICE_ROADMAP = 3;
    public static final int EARN_PRACTICE_FREE = 2;
    public static final int DAILY_PRACTICE_EARN_CAP = 5;
    public static final int EARN_WEEKLY_REVIEW = 10;
    public static final int EARN_EXAM_MINI = 10;
    public static final int EARN_EXAM_FULL = 25;
    public static final int EARN_WRITING_DAILY = 5;
    public static final int EARN_REPORT_RESOLVED = 5;

    // Mã vật phẩm / nguồn Xu
    public static final String ITEM_PRACTICE_SLOT = "PRACTICE_SLOT";
    public static final String ITEM_AI_WRITING_SLOT = "AI_WRITING_SLOT";
    public static final String ITEM_MENTOR_REVIEW_SLOT = "MENTOR_REVIEW_SLOT";
    public static final String ITEM_UNLOCK_FULL_MOCK = "UNLOCK_FULL_MOCK";

    private final UserRepository userRepository;
    private final CoinTransactionRepository transactionRepository;
    private final UserUnlockedExamRepository unlockedExamRepository;
    private final ExamRepository examRepository;
    private final LearnerQuotaService quotaService;

    public record RedeemResult(int spentCoins, int newBalance, String message) {}

    /**
     * Cộng Xu có bảo vệ chống cộng trùng theo referenceKey.
     * Trả về số Xu thực tế đã cộng (0 nếu đã nhận rồi hoặc không tìm thấy tài khoản).
     */
    @Transactional
    public int earnCoins(Long userId, int amount, String itemCode, String referenceKey, String description) {
        if (userId == null || amount <= 0 || referenceKey == null || referenceKey.isBlank()) {
            return 0;
        }
        if (transactionRepository.existsByUserIdAndReferenceKey(userId, referenceKey)) {
            return 0;
        }
        User user = userRepository.findForUpdate(userId).orElse(null);
        if (user == null) {
            return 0;
        }
        int current = user.getCoinBalance() != null ? user.getCoinBalance() : 0;
        int next = current + amount;
        user.setCoinBalance(next);
        userRepository.save(user);
        try {
            transactionRepository.saveAndFlush(new CoinTransaction(
                    userId, amount, next, "EARN", itemCode, referenceKey, description));
        } catch (DataIntegrityViolationException dup) {
            // Concurrent request already inserted this idempotency key; revert local increment via rollback
            throw dup;
        }
        return amount;
    }

    @Transactional
    public int earnDailyActiveReward(Long userId) {
        LocalDate today = LocalDate.now();
        return earnCoins(userId, EARN_DAILY_ACTIVE, "EARN_DAILY_ACTIVE",
                "DAILY_ACTIVE:" + today, "Thưởng hoàn thành bài học đầu tiên ngày " + today);
    }

    @Transactional
    public int earnPracticeReward(Long userId, Long attemptId, boolean isRoadmap, int answeredCount, int totalCount) {
        if (userId == null || attemptId == null || totalCount <= 0) return 0;
        // Chống farm: yêu cầu trả lời tối thiểu 50% số câu (làm tròn lên)
        if (answeredCount * 2 < totalCount) return 0;

        LocalDate today = LocalDate.now();
        LocalDateTime start = today.atStartOfDay();
        LocalDateTime end = today.atTime(23, 59, 59);
        long earnedToday = transactionRepository.countByUserIdAndItemCodeAndCreatedAtBetween(
                userId, "EARN_PRACTICE", start, end);
        if (earnedToday >= DAILY_PRACTICE_EARN_CAP) {
            return 0;
        }
        int reward = isRoadmap ? EARN_PRACTICE_ROADMAP : EARN_PRACTICE_FREE;
        String label = isRoadmap ? "Hoàn thành bài Lộ trình" : "Hoàn thành bài Luyện tập theo dạng";
        return earnCoins(userId, reward, "EARN_PRACTICE",
                "PRACTICE_ATTEMPT:" + attemptId, label + " (#" + attemptId + ")");
    }

    @Transactional
    public int earnWeeklyReviewReward(Long userId) {
        if (userId == null) return 0;
        LocalDate today = LocalDate.now();
        WeekFields wf = WeekFields.ISO;
        String weekKey = today.get(wf.weekBasedYear()) + "-W" + String.format("%02d", today.get(wf.weekOfWeekBasedYear()));
        return earnCoins(userId, EARN_WEEKLY_REVIEW, "EARN_WEEKLY_REVIEW",
                "WEEKLY_REVIEW:" + weekKey, "Thưởng hoàn thành bài Ôn tuần " + weekKey);
    }

    @Transactional
    public int earnExamReward(Long userId, Exam exam, int answeredCount, int totalItems) {
        if (userId == null || exam == null || exam.getId() == null) return 0;
        int total = Math.max(1, totalItems);
        // Chống farm: yêu cầu làm tối thiểu 30% số câu của đề (hoặc ít nhất 1 câu viết nếu đề chỉ có viết)
        if (answeredCount * 10 < total * 3) return 0;
        boolean full = exam.getKind() == ExamKind.FULL;
        int reward = full ? EARN_EXAM_FULL : EARN_EXAM_MINI;
        return earnCoins(userId, reward, "EARN_EXAM",
                "EXAM_FIRST_COMPLETE:" + exam.getId(),
                "Hoàn thành lần đầu đề thi: " + exam.getName());
    }

    @Transactional
    public int earnWritingDailyReward(Long userId) {
        if (userId == null) return 0;
        LocalDate today = LocalDate.now();
        return earnCoins(userId, EARN_WRITING_DAILY, "EARN_WRITING",
                "DAILY_WRITING:" + today, "Thưởng luyện viết ngày " + today);
    }

    @Transactional
    public int earnReportReward(Long userId, Long reportId, String questionCode) {
        if (userId == null || reportId == null) return 0;
        String codeLabel = questionCode != null && !questionCode.isBlank() ? questionCode : ("báo lỗi #" + reportId);
        return earnCoins(userId, EARN_REPORT_RESOLVED, "EARN_REPORT",
                "REPORT_RESOLVED:" + reportId, "Thưởng báo lỗi câu hỏi chính xác (" + codeLabel + ")");
    }

    @Transactional
    public RedeemResult redeemPracticeSlot(UserDTO userDto) {
        requireLearner(userDto);
        if (userDto.isVip()) {
            throw new IllegalArgumentException("Tài khoản VIP đã được luyện tập không giới hạn.");
        }
        User user = deductCoins(userDto.getId(), COST_PRACTICE_SLOT, ITEM_PRACTICE_SLOT,
                "Đổi +1 lượt Luyện tập theo dạng trong ngày");
        quotaService.grantBonusPractice(user.getId());
        return new RedeemResult(COST_PRACTICE_SLOT, user.getCoinBalance(),
                "Đã đổi thành công +1 lượt Luyện tập theo dạng hôm nay (-" + COST_PRACTICE_SLOT + " Xu)!");
    }

    @Transactional
    public RedeemResult redeemAiWritingSlot(UserDTO userDto) {
        requireLearner(userDto);
        User user = deductCoins(userDto.getId(), COST_AI_WRITING_SLOT, ITEM_AI_WRITING_SLOT,
                "Đổi +1 lượt AI chấm bài Viết trong ngày");
        quotaService.grantBonusAiWriting(user.getId());
        return new RedeemResult(COST_AI_WRITING_SLOT, user.getCoinBalance(),
                "Đã đổi thành công +1 lượt AI chấm Viết hôm nay (-" + COST_AI_WRITING_SLOT + " Xu)!");
    }

    @Transactional
    public RedeemResult redeemMentorReviewSlot(UserDTO userDto) {
        requireLearner(userDto);
        if (!userDto.isVip()) {
            throw new IllegalArgumentException("Đổi lượt Mentor (Giáo viên) chấm chỉ áp dụng cho tài khoản VIP.");
        }
        User user = deductCoins(userDto.getId(), COST_MENTOR_REVIEW_SLOT, ITEM_MENTOR_REVIEW_SLOT,
                "Đổi +1 lượt Mentor chấm bài Viết trong tuần");
        quotaService.grantBonusTeacherReview(user.getId());
        return new RedeemResult(COST_MENTOR_REVIEW_SLOT, user.getCoinBalance(),
                "Đã đổi thành công +1 lượt Mentor chấm bài tuần này (-" + COST_MENTOR_REVIEW_SLOT + " Xu)!");
    }

    @Transactional
    public RedeemResult redeemFullMockExam(UserDTO userDto, Long examId) {
        requireLearner(userDto);
        if (userDto.isVip()) {
            throw new IllegalArgumentException("Tài khoản VIP đã mở khóa toàn bộ kho đề thi.");
        }
        if (examId == null) {
            throw new IllegalArgumentException("Vui lòng chọn đề Full Mock muốn mở khóa.");
        }
        Exam exam = examRepository.findForComposerById(examId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đề thi đã chọn."));
        boolean isPublished = exam.getStatus() == ExamStatus.PUBLISHED
                || (exam.getStatus() == ExamStatus.PENDING_APPROVAL && "ARCHIVE".equals(exam.getPendingAction()));
        if (!isPublished || exam.getKind() != ExamKind.FULL) {
            throw new IllegalArgumentException("Chỉ có thể dùng Xu để mở khóa đề Full Mock đang phát hành.");
        }
        Long defaultFreeId = findDefaultFreeMockExamId(exam.getTrack());
        if (Objects.equals(defaultFreeId, examId)) {
            throw new IllegalArgumentException("Đề này đã được mở miễn phí mặc định cho tài khoản của bạn.");
        }
        if (unlockedExamRepository.existsByUserIdAndExamId(userDto.getId(), examId)) {
            throw new IllegalArgumentException("Bạn đã mở khóa đề \"" + exam.getName() + "\" trước đó rồi.");
        }

        User user = deductCoins(userDto.getId(), COST_UNLOCK_FULL_MOCK, ITEM_UNLOCK_FULL_MOCK,
                "Mở khóa vĩnh viễn đề Full Mock: " + exam.getName());
        unlockedExamRepository.save(new UserUnlockedExam(user.getId(), examId, COST_UNLOCK_FULL_MOCK));
        return new RedeemResult(COST_UNLOCK_FULL_MOCK, user.getCoinBalance(),
                "Đã mở khóa thành công đề \"" + exam.getName() + "\" (-" + COST_UNLOCK_FULL_MOCK + " Xu)!");
    }

    private Long findDefaultFreeMockExamId(Track track) {
        for (Exam listed : examRepository.findAllForLibrary()) {
            boolean pub = listed.getStatus() == ExamStatus.PUBLISHED
                    || (listed.getStatus() == ExamStatus.PENDING_APPROVAL && "ARCHIVE".equals(listed.getPendingAction()));
            if (pub && listed.getKind() == ExamKind.FULL && listed.getTrack() == track) {
                return listed.getId();
            }
        }
        return null;
    }

    private User deductCoins(Long userId, int cost, String itemCode, String description) {
        User user = userRepository.findForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản học viên."));
        int current = user.getCoinBalance() != null ? user.getCoinBalance() : 0;
        if (current < cost) {
            throw new IllegalArgumentException("Số dư Xu không đủ (hiện có " + current + " Xu, cần " + cost + " Xu).");
        }
        int next = current - cost;
        user.setCoinBalance(next);
        userRepository.save(user);
        transactionRepository.save(new CoinTransaction(
                userId, -cost, next, "REDEEM", itemCode, "REDEEM:" + UUID.randomUUID(), description));
        return user;
    }

    private static void requireLearner(UserDTO userDto) {
        if (userDto == null || userDto.getId() == null) {
            throw new IllegalArgumentException("Vui lòng đăng nhập để sử dụng Xu.");
        }
    }

    @Transactional(readOnly = true)
    public int getBalance(Long userId) {
        if (userId == null) return 0;
        return userRepository.findById(userId)
                .map(u -> u.getCoinBalance() != null ? u.getCoinBalance() : 0)
                .orElse(0);
    }

    @Transactional(readOnly = true)
    public List<CoinTransaction> getTransactions(Long userId) {
        if (userId == null) return List.of();
        return transactionRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    @Transactional(readOnly = true)
    public Page<CoinTransaction> getTransactionsPage(Long userId, int page, int size) {
        List<CoinTransaction> all = getTransactions(userId);
        int total = all.size();
        int totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / size);
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        int from = Math.min(safePage * size, total);
        int to = Math.min(from + size, total);
        List<CoinTransaction> slice = total == 0 ? List.of() : all.subList(from, to);
        return new PageImpl<>(slice, PageRequest.of(safePage, size), total);
    }

    @Transactional(readOnly = true)
    public Set<Long> getUnlockedExamIds(Long userId) {
        if (userId == null) return Set.of();
        return unlockedExamRepository.findExamIdsByUserId(userId);
    }

    @Transactional(readOnly = true)
    public void syncSessionBalance(HttpSession session) {
        if (session == null) return;
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null || user.getId() == null) return;
        userRepository.findById(user.getId()).ifPresent(dbUser -> {
            user.setCoinBalance(dbUser.getCoinBalance() != null ? dbUser.getCoinBalance() : 0);
            session.setAttribute(AuthHelper.SESSION_KEY, user);
        });
    }
}
