package com.hottopik.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.dto.UserDTO;
import com.hottopik.entity.UserDailyQuota;
import com.hottopik.entity.WritingSubmission;
import com.hottopik.entity.exam.Exam;
import com.hottopik.entity.exam.ExamKind;
import com.hottopik.entity.exam.Track;
import com.hottopik.repository.UserDailyQuotaRepository;
import com.hottopik.repository.WritingSubmissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LearnerQuotaService {

    private final UserDailyQuotaRepository dailyQuotaRepository;
    private final WritingSubmissionRepository writingSubmissionRepository;
    private final ObjectMapper json;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hottopik.repository.UserUnlockedExamRepository unlockedExamRepository;

    public static final int FREE_DAILY_PRACTICE_LIMIT = 3;
    public static final int FREE_DAILY_AI_WRITING_LIMIT = 2;
    public static final int VIP_DAILY_AI_WRITING_LIMIT = 20;
    public static final int VIP_WEEKLY_TEACHER_REVIEW_LIMIT = 2;

    private static final DateTimeFormatter FMT_SUBMITTED = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public record PracticeQuotaInfo(
            boolean isVip,
            int dailyLimit,
            int usedCount,
            int remainingCount,
            boolean canPractice,
            String message
    ) {}

    public record AiWritingQuotaInfo(
            boolean isVip,
            int dailyLimit,
            int usedCount,
            int remainingCount,
            boolean isQuestionAllowed,
            boolean canGrade,
            String message
    ) {}

    public record TeacherReviewQuotaInfo(
            boolean isVip,
            int weeklyLimit,
            int usedCount,
            int remainingCount,
            boolean canSubmit,
            String message
    ) {}

    @Transactional
    public UserDailyQuota getOrCreateDailyQuota(Long userId, LocalDate date) {
        if (userId == null) return null;
        if (date == null) date = LocalDate.now();
        Optional<UserDailyQuota> existing = dailyQuotaRepository.findByUserIdAndUsageDate(userId, date);
        if (existing.isPresent()) {
            return existing.get();
        }
        UserDailyQuota created = new UserDailyQuota(userId, date);
        try {
            return dailyQuotaRepository.save(created);
        } catch (Exception e) {
            // Concurrent insert protection
            return dailyQuotaRepository.findByUserIdAndUsageDate(userId, date).orElse(created);
        }
    }

    /**
     * Kiểm tra hạn mức Luyện tập:
     * - Free: Tối đa 3 lần / ngày (tính chung Roadmap, Hôm nay, Luyện tập).
     * - VIP: Không giới hạn.
     */
    @Transactional(readOnly = true)
    public PracticeQuotaInfo getPracticeQuota(UserDTO user) {
        if (user == null || user.getId() == null) {
            return new PracticeQuotaInfo(false, FREE_DAILY_PRACTICE_LIMIT, 0, FREE_DAILY_PRACTICE_LIMIT, true, "");
        }
        boolean isVip = user.isVip();
        if (isVip) {
            return new PracticeQuotaInfo(true, Integer.MAX_VALUE, 0, 999, true, "Không giới hạn");
        }
        LocalDate today = LocalDate.now();
        Optional<UserDailyQuota> todayOpt = dailyQuotaRepository.findByUserIdAndUsageDate(user.getId(), today);
        int used = todayOpt.map(UserDailyQuota::getPracticeCount).orElse(0);
        int bonus = todayOpt.map(UserDailyQuota::getBonusPracticeCount).orElse(0);
        int effectiveLimit = FREE_DAILY_PRACTICE_LIMIT + Math.max(0, bonus);
        int remaining = Math.max(0, effectiveLimit - used);
        boolean canPractice = remaining > 0;
        String msg = canPractice
                ? "Còn " + remaining + "/" + effectiveLimit + " lượt luyện tập hôm nay"
                : "Bạn đã sử dụng hết " + effectiveLimit + " lượt luyện tập hôm nay. Hãy đổi thêm lượt bằng Xu hoặc nâng cấp VIP để luyện tập không giới hạn!";
        return new PracticeQuotaInfo(false, effectiveLimit, used, remaining, canPractice, msg);
    }

    /**
     * Tiêu thụ 1 lượt Luyện tập (chỉ ghi nhận khi người dùng không phải VIP).
     */
    @Transactional
    public void consumePracticeQuota(UserDTO user) {
        if (user == null || user.getId() == null || user.isVip()) {
            return;
        }
        LocalDate today = LocalDate.now();
        UserDailyQuota quota = getOrCreateDailyQuota(user.getId(), today);
        if (quota != null) {
            quota.setPracticeCount(quota.getPracticeCount() + 1);
            dailyQuotaRepository.save(quota);
        }
    }

    /**
     * Kiểm tra hạn mức AI chấm Viết:
     * - Free: 2 lượt / ngày (CHỈ áp dụng cho câu 51, 52; câu 53, 54 bị khóa yêu cầu VIP).
     * - VIP: 20 lượt / ngày (chấm tất cả câu 51, 52, 53, 54).
     */
    @Transactional(readOnly = true)
    public AiWritingQuotaInfo getAiWritingQuota(UserDTO user, int questionNo) {
        boolean isVip = user != null && user.isVip();
        int baseLimit = isVip ? VIP_DAILY_AI_WRITING_LIMIT : FREE_DAILY_AI_WRITING_LIMIT;
        boolean questionAllowed = isVip || (questionNo <= 52);

        if (user == null || user.getId() == null) {
            return new AiWritingQuotaInfo(isVip, baseLimit, 0, baseLimit, questionAllowed, questionAllowed, "");
        }

        LocalDate today = LocalDate.now();
        Optional<UserDailyQuota> todayOpt = dailyQuotaRepository.findByUserIdAndUsageDate(user.getId(), today);
        int used = todayOpt.map(UserDailyQuota::getAiWritingCount).orElse(0);
        int bonus = todayOpt.map(UserDailyQuota::getBonusAiWritingCount).orElse(0);
        int limit = baseLimit + Math.max(0, bonus);
        int remaining = Math.max(0, limit - used);

        if (!questionAllowed) {
            return new AiWritingQuotaInfo(false, limit, used, remaining, false, false,
                    "Luyện viết và chấm AI câu " + questionNo + " là quyền lợi dành riêng cho học viên VIP.");
        }

        boolean canGrade = remaining > 0;
        String msg = canGrade
                ? "Còn " + remaining + "/" + limit + " lượt AI chấm hôm nay"
                : "Bạn đã sử dụng hết " + limit + " lượt AI chấm hôm nay.";
        return new AiWritingQuotaInfo(isVip, limit, used, remaining, true, canGrade, msg);
    }

    /**
     * Tiêu thụ 1 lượt AI chấm Viết.
     */
    @Transactional
    public void consumeAiWritingQuota(UserDTO user) {
        if (user == null || user.getId() == null) {
            return;
        }
        LocalDate today = LocalDate.now();
        UserDailyQuota quota = getOrCreateDailyQuota(user.getId(), today);
        if (quota != null) {
            quota.setAiWritingCount(quota.getAiWritingCount() + 1);
            dailyQuotaRepository.save(quota);
        }
    }

    /**
     * Kiểm tra hạn mức Gửi Giáo viên chấm:
     * - Free: 0 bài (vô hiệu hóa nút gửi, yêu cầu nâng cấp VIP).
     * - VIP: 2 bài / tuần (tính từ Thứ 2 đến Chủ nhật).
     */
    @Transactional(readOnly = true)
    public TeacherReviewQuotaInfo getTeacherReviewQuota(UserDTO user) {
        if (user == null || !user.isVip()) {
            return new TeacherReviewQuotaInfo(false, 0, 0, 0, false,
                    "Gửi bài cho Giáo viên chấm là quyền lợi dành riêng cho học viên VIP.");
        }

        LocalDate now = LocalDate.now();
        LocalDate monday = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate sunday = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        LocalDateTime startOfWeek = monday.atStartOfDay();
        LocalDateTime endOfWeek = sunday.atTime(23, 59, 59);

        List<WritingSubmission> list = writingSubmissionRepository.findByLearnerId(user.getId());
        int usedThisWeek = 0;

        for (WritingSubmission sub : list) {
            if ("draft".equalsIgnoreCase(sub.getStatus()) || "submitted".equalsIgnoreCase(sub.getStatus())) {
                continue;
            }
            // Parse submittedAt from payload
            LocalDateTime subTime = extractSubmittedAt(sub.getPayload());
            if (subTime != null && !subTime.isBefore(startOfWeek) && !subTime.isAfter(endOfWeek)) {
                usedThisWeek++;
            }
        }

        int weeklyBonus = dailyQuotaRepository.findByUserIdAndUsageDateBetween(user.getId(), monday, sunday).stream()
                .mapToInt(q -> Math.max(0, q.getBonusTeacherReviewCount()))
                .sum();
        int effectiveWeeklyLimit = VIP_WEEKLY_TEACHER_REVIEW_LIMIT + weeklyBonus;
        int remaining = Math.max(0, effectiveWeeklyLimit - usedThisWeek);
        boolean canSubmit = remaining > 0;
        String msg = canSubmit
                ? "Còn " + remaining + "/" + effectiveWeeklyLimit + " bài gửi Giáo viên trong tuần này"
                : "Bạn đã sử dụng hết hạn mức " + effectiveWeeklyLimit + " bài gửi Giáo viên tuần này (hoặc dùng Xu để đổi thêm lượt).";

        return new TeacherReviewQuotaInfo(true, effectiveWeeklyLimit, usedThisWeek, remaining, canSubmit, msg);
    }

    @Transactional
    public void grantBonusPractice(Long userId) {
        if (userId == null) return;
        UserDailyQuota quota = getOrCreateDailyQuota(userId, LocalDate.now());
        if (quota != null) {
            quota.setBonusPracticeCount(quota.getBonusPracticeCount() + 1);
            dailyQuotaRepository.save(quota);
        }
    }

    @Transactional
    public void grantBonusAiWriting(Long userId) {
        if (userId == null) return;
        UserDailyQuota quota = getOrCreateDailyQuota(userId, LocalDate.now());
        if (quota != null) {
            quota.setBonusAiWritingCount(quota.getBonusAiWritingCount() + 1);
            dailyQuotaRepository.save(quota);
        }
    }

    @Transactional
    public void grantBonusTeacherReview(Long userId) {
        if (userId == null) return;
        UserDailyQuota quota = getOrCreateDailyQuota(userId, LocalDate.now());
        if (quota != null) {
            quota.setBonusTeacherReviewCount(quota.getBonusTeacherReviewCount() + 1);
            dailyQuotaRepository.save(quota);
        }
    }

    /**
     * Kiểm tra Đề thi có được phép làm miễn phí hay không:
     * - Free: Chỉ được làm 1 đề Full Mock TOPIK I và 1 đề Full Mock TOPIK II, hoặc đề Full Mock đã mở bằng Xu.
     * - VIP: Được làm tất cả.
     */
    public boolean isExamAllowed(UserDTO user, Exam exam, List<Exam> fullMockListForTrack) {
        if (user != null && user.isVip()) {
            return true;
        }
        if (exam == null || exam.getKind() != ExamKind.FULL) {
            return false;
        }
        if (user != null && user.getId() != null && unlockedExamRepository != null
                && unlockedExamRepository.existsByUserIdAndExamId(user.getId(), exam.getId())) {
            return true;
        }
        if (fullMockListForTrack == null || fullMockListForTrack.isEmpty()) {
            return false;
        }
        // Cho phép đề Full Mock đầu tiên trong danh sách của track tương ứng
        Long allowedFreeExamId = fullMockListForTrack.get(0).getId();
        return Objects.equals(exam.getId(), allowedFreeExamId);
    }

    private LocalDateTime extractSubmittedAt(String payload) {
        if (payload == null || payload.isBlank()) return null;
        try {
            JsonNode node = json.readTree(payload);
            String submittedAtStr = node.path("submittedAt").asText(null);
            if (submittedAtStr != null && !submittedAtStr.isBlank()) {
                return LocalDateTime.parse(submittedAtStr, FMT_SUBMITTED);
            }
        } catch (Exception ignored) {}
        return null;
    }
}
