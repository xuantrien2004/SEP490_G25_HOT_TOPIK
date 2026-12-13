package com.hottopik.service.exam; // gói com.hottopik.service.exam

import com.fasterxml.jackson.databind.ObjectMapper; // ghi answersJson
import com.hottopik.dto.WritingSubmissionDTO; // bài Viết (payload writing_submissions)
import com.hottopik.dto.WritingSubmissionDTO.CriterionScore; // điểm từng tiêu chí
import com.hottopik.entity.User; // tài khoản học viên
import com.hottopik.entity.exam.Exam; // đề thi
import com.hottopik.entity.exam.ExamAttempt; // lượt làm đề
import com.hottopik.entity.exam.ExamItem; // câu trắc nghiệm trong đề
import com.hottopik.entity.exam.ExamKind; // loại đề (FULL)
import com.hottopik.entity.exam.ExamStatus; // trạng thái đề (PUBLISHED)
import com.hottopik.entity.exam.Skill; // kỹ năng
import com.hottopik.entity.exam.Track; // khung TOPIK I / II
import com.hottopik.entity.exam.WritingCriterion; // tiêu chí chấm Viết
import com.hottopik.entity.exam.WritingPrompt; // câu Viết trong đề
import com.hottopik.repository.UserRepository; // bảng users
import com.hottopik.repository.exam.ExamAttemptRepository; // bảng exam_attempts
import com.hottopik.repository.exam.ExamRepository; // bảng exams
import com.hottopik.service.WritingSubmissionService; // lưu bài Viết
import org.slf4j.Logger; // ghi log
import org.slf4j.LoggerFactory; // tạo logger
import org.springframework.boot.ApplicationArguments; // tham số khởi động
import org.springframework.boot.ApplicationRunner; // chạy 1 lần khi khởi động
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty; // bật/tắt bằng cấu hình
import org.springframework.core.annotation.Order; // thứ tự chạy
import org.springframework.stereotype.Component; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.LocalDateTime; // ngày giờ
import java.time.format.DateTimeFormatter; // định dạng ngày giờ trong payload
import java.util.ArrayList; // danh sách động
import java.util.LinkedHashMap; // map giữ thứ tự
import java.util.List; // danh sách
import java.util.Map; // map
import java.util.Objects; // tiện ích null
import java.util.Random; // số ngẫu nhiên có hạt giống (kết quả ổn định)

// ===== FullMockHistorySeeder: LỊCH SỬ LÀM ĐỀ FULL MOCK MẪU (TOPIK I + TOPIK II) =====
// Tạo các lượt làm Full Mock ĐÃ NỘP cho học viên mẫu viplearner@hottopik.com để trang Tiến độ có đủ dữ liệu biểu đồ.
// Lượt làm được tạo bằng LearnerExamService.start() (cùng luồng với học viên bấm "Làm đề") rồi ghi đáp án, thời gian
// từng phần và lúc nộp; bài Viết TOPIK II lưu vào writing_submissions kèm điểm theo tiêu chí. Mọi dữ liệu là bản ghi thật
// trong exam_attempts / writing_submissions nên hiện ở Lịch sử làm bài, trang kết quả và biểu đồ Tiến độ.
// Lượt mẫu được đánh dấu "_seed" trong answersJson: khung đã có lượt mẫu bản hiện tại thì không tạo nữa; lượt mẫu bản cũ
// (chưa đánh dấu) được thay bằng bản mới. Lượt học viên tự làm luôn được giữ nguyên. Tắt bằng hottopik.seed.mock-history=false.
@Component // Spring bean
@Order(45) // chạy sau SamplePaperSeeder (30) và PlacementBankSeeder (40): đề đã có sẵn
@ConditionalOnProperty(name = "hottopik.seed.mock-history", havingValue = "true", matchIfMissing = true) // mặc định bật
public class FullMockHistorySeeder implements ApplicationRunner { // Spring gọi run() khi khởi động

    private static final Logger log = LoggerFactory.getLogger(FullMockHistorySeeder.class); // logger
    private static final String LEARNER_EMAIL = "viplearner@hottopik.com"; // học viên mẫu (VIP, mục tiêu TOPIK 5)
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // định dạng ngày nộp trong payload
    private static final String SEED_KEY = "_seed"; // khoá đánh dấu lượt mẫu trong answersJson (không trùng khoá câu "q…"/"w…")
    private static final String SEED_VERSION = "mock-history-v2"; // phiên bản dữ liệu mẫu hiện tại
    // Nhận xét của bài Viết mẫu: nhận ra lượt mẫu bản cũ (chưa có SEED_KEY) để thay bằng bản mới
    private static final java.util.Set<String> SEED_FEEDBACKS = java.util.Set.of(
            "Bài viết đáp ứng tốt yêu cầu đề, bố cục rõ ràng; chú ý thêm độ chính xác của ngữ pháp và đuôi câu.", // mức khá
            "Bài viết đã có ý chính nhưng triển khai chưa đầy đủ; cần dùng từ vựng, ngữ pháp trung cấp đa dạng hơn.", // mức trung bình
            "Bài viết còn thiếu nhiều nội dung đề yêu cầu; hãy xem lại tiêu chí chấm và bài mẫu để luyện thêm."); // mức thấp
    // Tổng điểm dự kiến từng lượt (theo thời gian): TOPIK I đi lên và vượt mốc TOPIK 2 (140đ) ở lượt cuối
    private static final int[] TOPIK_I_PLAN = {92, 104, 99, 118, 126, 121, 138, 152};
    // Đề của từng lượt TOPIK I (vị trí trong danh sách đề, chia lấy dư số đề): đề đầu làm 3 lần, đề thứ 2 làm 2 lần, còn lại 1 lần
    private static final int[] TOPIK_I_EXAMS = {0, 0, 1, 2, 0, 3, 1, 4};
    // TOPIK II đi lên đều, tiến gần mục tiêu TOPIK 5 (190đ)
    private static final int[] TOPIK_II_PLAN = {105, 118, 112, 130, 141, 137, 152, 163, 158, 171, 180, 186};
    // Đề của từng lượt TOPIK II: đề đầu làm 4 lần, 2 đề làm 2 lần, các đề còn lại 1 lần
    private static final int[] TOPIK_II_EXAMS = {0, 0, 1, 0, 2, 1, 3, 4, 2, 5, 0, 6};

    private final UserRepository users; // tìm học viên mẫu
    private final ExamRepository exams; // tìm đề Full Mock đã phát hành
    private final ExamAttemptRepository attempts; // lưu lượt làm
    private final LearnerExamService learnerExams; // tạo lượt làm theo đúng luồng hệ thống
    private final WritingSubmissionService writingSubmissions; // lưu bài Viết
    private final WritingCriterionService criteria; // tiêu chí chấm Viết (tên + điểm tối đa)
    private final ObjectMapper json = new ObjectMapper(); // ghi answersJson

    // Spring tiêm các phụ thuộc
    // [Luồng] Constructor: Spring tự tạo bean FullMockHistorySeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public FullMockHistorySeeder(UserRepository users, ExamRepository exams, ExamAttemptRepository attempts,
                                 LearnerExamService learnerExams, WritingSubmissionService writingSubmissions, // service làm đề, service bài Viết
                                 WritingCriterionService criteria) { // service tiêu chí
        this.users = users; // repo người dùng
        this.exams = exams; // repo đề
        this.attempts = attempts; // repo lượt làm
        this.learnerExams = learnerExams; // service làm đề
        this.writingSubmissions = writingSubmissions; // service bài Viết
        this.criteria = criteria; // service tiêu chí
    }

    // ===== CHẠY KHI KHỞI ĐỘNG =====
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @Override
    @Transactional // 1 giao dịch: lỗi thì không ghi dở dang
    public void run(ApplicationArguments args) {
        User learner = users.findByEmail(LEARNER_EMAIL).orElse(null); // học viên mẫu → UserRepository.findByEmail() dòng 20
        if (learner == null) { // chưa có tài khoản mẫu
            log.info("Bỏ qua lịch sử Full Mock mẫu: chưa có tài khoản {}.", LEARNER_EMAIL); // ghi log
            return; // dừng
        }
        int seededI = prepareTrack(learner, Track.TOPIK_I) // dọn lượt mẫu cũ; đã có bản hiện tại thì bỏ qua → FullMockHistorySeeder.prepareTrack() dòng 110
                ? seedTrack(learner, Track.TOPIK_I, TOPIK_I_PLAN, TOPIK_I_EXAMS, LocalDateTime.now().minusHours(3), 17) : 0; // 8 lượt, cách nhau ~17 ngày, lượt cuối 3 giờ trước → FullMockHistorySeeder.seedTrack() dòng 141
        int seededII = prepareTrack(learner, Track.TOPIK_II) // tương tự cho TOPIK II → FullMockHistorySeeder.prepareTrack() dòng 110
                ? seedTrack(learner, Track.TOPIK_II, TOPIK_II_PLAN, TOPIK_II_EXAMS, LocalDateTime.now().minusDays(1), 12) : 0; // 12 lượt, cách nhau ~12 ngày, lượt cuối hôm qua → FullMockHistorySeeder.seedTrack() dòng 141
        log.info("Lịch sử Full Mock mẫu cho {}: thêm {} lượt TOPIK I, {} lượt TOPIK II.", LEARNER_EMAIL, seededI, seededII); // ghi log
    }

    // Hàm phụ: true nếu cần tạo lượt mẫu cho khung. Khung đã có lượt mẫu bản hiện tại -> false.
    // Lượt mẫu bản cũ (không có SEED_KEY nhưng bài Viết mang nhận xét mẫu) bị xoá cùng bài Viết để thay bằng bản mới.
    // [Luồng] Gọi từ: FullMockHistorySeeder.run() dòng 100, 102
    private boolean prepareTrack(User learner, Track track) {
        List<ExamAttempt> done = attempts.findCompletedFullMockByUser(learner.getId()).stream() // lượt đã nộp của học viên → ExamAttemptRepository.findCompletedFullMockByUser() dòng 29
                .filter(a -> a.getExam().getTrack() == track).toList(); // thuộc khung
        if (done.stream().anyMatch(a -> SEED_VERSION.equals(seedMark(a)))) return false; // đã có bản hiện tại → FullMockHistorySeeder.seedMark() dòng 124
        for (ExamAttempt a : done) { // tìm lượt mẫu bản cũ
            if (seedMark(a) != null) { delete(learner, a); continue; } // lượt mẫu phiên bản khác -> xoá → FullMockHistorySeeder.seedMark() dòng 124 → FullMockHistorySeeder.delete() dòng 131
            var subs = writingSubmissions.examSubmissions(learner.getId(), a.getId()).values(); // bài Viết của lượt → WritingSubmissionService.examSubmissions() dòng 227
            if (!subs.isEmpty() && subs.stream().allMatch(s -> SEED_FEEDBACKS.contains(s.getOverallFeedback()))) delete(learner, a); // toàn bài Viết mẫu -> lượt mẫu bản cũ → FullMockHistorySeeder.delete() dòng 131
        }
        return true; // cần tạo lượt mẫu
    }

    // Hàm phụ: giá trị SEED_KEY trong answersJson của lượt (null nếu lượt học viên tự làm)
    // [Luồng] Gọi từ: FullMockHistorySeeder.prepareTrack() dòng 113, 115
    private String seedMark(ExamAttempt a) {
        try { return Objects.toString(json.readTree(a.getAnswersJson()).path(SEED_KEY).textValue(), null); } // đọc khoá đánh dấu
        catch (Exception e) { return null; } // JSON lỗi -> coi như không đánh dấu
    }

    // Hàm phụ: xoá 1 lượt mẫu và các bài Viết của lượt đó
    // [Luồng] Gọi từ: FullMockHistorySeeder.prepareTrack() dòng 115, 117
    private void delete(User learner, ExamAttempt a) {
        for (WritingSubmissionDTO s : writingSubmissions.examSubmissions(learner.getId(), a.getId()).values()) { // bài Viết của lượt → WritingSubmissionService.examSubmissions() dòng 227
            writingSubmissions.deleteSeeded(s.getId()); // xoá bài Viết → WritingSubmissionService.deleteSeeded() dòng 190
        }
        attempts.delete(a); // xoá lượt
        attempts.flush(); // ghi xuống DB ngay
    }

    // Hàm phụ: tạo các lượt đã nộp của 1 khung theo kế hoạch điểm và thứ tự đề; lượt cuối nộp lúc last; trả số lượt đã tạo
    // [Luồng] Gọi từ: FullMockHistorySeeder.run() dòng 101, 103
    private int seedTrack(User learner, Track track, int[] plan, int[] examOrder, LocalDateTime last, int gapDays) {
        int parts = track == Track.TOPIK_I ? 2 : 3; // số phần bắt buộc: TOPIK I Nghe + Đọc, TOPIK II Nghe + Đọc + Viết
        List<Exam> pool = exams.findAllForLibrary().stream() // đề Full Mock đã phát hành của khung → ExamRepository.findAllForLibrary() dòng 29
                .filter(e -> e.getTrack() == track && e.getKind() == ExamKind.FULL && e.getStatus() == ExamStatus.PUBLISHED) // đúng khung, Full, đã phát hành
                .filter(e -> !e.getItems().isEmpty() && LearnerExamService.availableSkills(e).size() == parts) // đủ các phần (bỏ đề chỉ có Viết…) → LearnerExamService.availableSkills() dòng 749
                .sorted((a, b) -> Long.compare(a.getId(), b.getId())) // id tăng dần
                .toList(); // danh sách
        if (pool.isEmpty()) return 0; // không có đề -> bỏ qua
        int max = track == Track.TOPIK_I ? 200 : 300; // thang điểm khung
        int created = 0; // số lượt đã tạo
        for (int i = 0; i < plan.length; i++) { // mỗi lượt theo kế hoạch
            Exam exam = pool.get(examOrder[i] % pool.size()); // đề của lượt theo thứ tự định sẵn
            LocalDateTime completedAt = i == plan.length - 1 ? last.withSecond(0).withNano(0) // lượt cuối: đúng mốc last
                    : last.toLocalDate().minusDays((long) (plan.length - 1 - i) * gapDays).atTime(8 + (i * 5) % 13, (i * 17) % 60); // các lượt trước: lùi theo khoảng cách, giờ trong ngày thay đổi
            try { // đề không làm được (thiếu dữ liệu) thì bỏ qua lần này
                seedAttempt(learner, exam.getId(), plan[i] / (double) max, completedAt, new Random(track.ordinal() * 1000L + i)); // tạo 1 lượt → FullMockHistorySeeder.seedAttempt() dòng 167
                created++; // tăng đếm
            } catch (ExamDomainException e) { // đề chưa phát hành / thiếu dữ liệu
                log.warn("Bỏ qua đề {} khi tạo lịch sử mẫu: {}", exam.getId(), e.getMessage()); // ghi log
            }
        }
        return created; // số lượt đã tạo
    }

    // Hàm phụ: tạo 1 lượt Full Mock đã nộp với tỉ lệ đúng khoảng rate, thời gian từng phần và lúc nộp cho trước
    // [Luồng] Gọi từ: FullMockHistorySeeder.seedTrack() dòng 156
    private void seedAttempt(User learner, Long examId, double rate, LocalDateTime completedAt, Random rnd) {
        ExamAttempt attempt = learnerExams.start(learner.getId(), examId, true, true); // tạo lượt mới đúng luồng "Làm đề" (VIP) → LearnerExamService.start() dòng 197
        Exam exam = attempt.getExam(); // đề của lượt
        Map<String, String> answers = new LinkedHashMap<>(); // đáp án: "q<itemId>" -> 1..4, "w<promptId>" -> bài viết
        int correct = 0; // số câu đúng
        for (ExamItem item : exam.getItems()) { // từng câu trắc nghiệm
            double skillRate = rate + (item.getQuestion().getSkill() == Skill.LISTENING ? 0.04 : -0.02); // Nghe nhỉnh hơn Đọc một chút
            int right = item.getQuestion().getAnswerIndex(); // đáp án đúng (1..4)
            boolean ok = rnd.nextDouble() < skillRate; // trả lời đúng không
            if (!ok && rnd.nextDouble() < 0.08) continue; // vài câu bỏ trống
            answers.put("q" + item.getId(), Integer.toString(ok ? right : (right % 4) + 1)); // lựa chọn: đúng hoặc phương án kế tiếp (sai)
            if (ok) correct++; // đếm câu đúng
        }
        List<WritingPrompt> writing = exam.writingPrompts(); // câu Viết (TOPIK II) → Exam.writingPrompts() dòng 120
        for (WritingPrompt p : writing) { // từng câu Viết
            answers.put("w" + p.getId(), answerText(p)); // bài viết của học viên → FullMockHistorySeeder.answerText() dòng 255
        }
        answers.put(SEED_KEY, SEED_VERSION); // đánh dấu lượt mẫu (chỉ seeder đọc khoá này)
        try { attempt.setAnswersJson(json.writeValueAsString(answers)); } // ghi answersJson
        catch (Exception e) { throw new IllegalStateException("Không ghi được đáp án mẫu.", e); } // lỗi JSON

        // Thời gian: mỗi phần dùng gần hết giờ quy định; cột giây của phần lưu GIÂY CÒN LẠI (như LearnerExamService)
        int usedTotal = 0; // tổng giây đã dùng
        Skill last = null; // phần cuối (đang làm lúc nộp)
        for (Skill skill : LearnerExamService.availableSkills(exam)) { // các phần có trong đề → LearnerExamService.availableSkills() dòng 749
            int allotted = switch (skill) { // giây quy định
                case LISTENING -> (exam.getListeningMinutes() > 0 ? exam.getListeningMinutes() : 60) * 60; // Nghe
                case READING -> (exam.getReadingMinutes() > 0 ? exam.getReadingMinutes() : 70) * 60; // Đọc
                case WRITING -> (exam.getWritingMinutes() > 0 ? exam.getWritingMinutes() : 50) * 60; // Viết
            };
            int used = (int) (allotted * (0.78 + rnd.nextDouble() * 0.2)); // dùng 78–98% thời gian
            int left = allotted - used; // giây còn lại
            if (skill == Skill.LISTENING) attempt.setListeningSeconds(left); // còn lại phần Nghe
            else if (skill == Skill.READING) attempt.setReadingSeconds(left); // còn lại phần Đọc
            else attempt.setWritingSeconds(left); // còn lại phần Viết
            usedTotal += used; // cộng giây đã dùng
            last = skill; // phần cuối
        }
        attempt.setCurrentSkill(last); // phần đang ở lúc nộp
        attempt.setRemainingSeconds(last == Skill.LISTENING ? attempt.getListeningSeconds() // giây còn lại của phần cuối
                : last == Skill.READING ? attempt.getReadingSeconds() : Objects.requireNonNullElse(attempt.getWritingSeconds(), 0)); // Đọc hoặc Viết
        attempt.setStartedAt(completedAt.minusSeconds(usedTotal + 300L)); // lúc bắt đầu (kèm vài phút chuyển phần)
        attempt.setCompletedAt(completedAt); // lúc nộp
        attempt.setLastActiveAt(null); // đồng hồ đã dừng
        attempt.setCorrect(correct); // số câu đúng (như LearnerExamService.finish)
        attempts.saveAndFlush(attempt); // UPDATE lượt

        for (WritingPrompt p : writing) { // bài Viết của lượt
            writingSubmissions.recordExamResult(writingResult(learner, attempt, exam, p, answers.get("w" + p.getId()), rate, rnd)); // INSERT writing_submissions → WritingSubmissionService.recordExamResult() dòng 184 → FullMockHistorySeeder.writingResult() dòng 221
        }
    }

    // Hàm phụ: bài Viết đã chấm (trạng thái "submitted" = đã chấm AI) với điểm từng tiêu chí khoảng rate
    // [Luồng] Gọi từ: FullMockHistorySeeder.seedAttempt() dòng 215
    private WritingSubmissionDTO writingResult(User learner, ExamAttempt attempt, Exam exam, WritingPrompt p, String answer, double rate, Random rnd) {
        WritingSubmissionDTO s = new WritingSubmissionDTO(); // bài mới
        s.setExamAttemptId(attempt.getId()); // gắn lượt thi
        s.setLearnerId(learner.getId()); s.setLearnerName(learner.getDisplayName()); s.setLearnerEmail(learner.getEmail()); // học viên
        s.setPromptId(p.getId()); s.setQuestionNo(p.getNo()); s.setPrompt(p.getPromptKo()); // đề
        s.setSourceId(p.getSource() == null ? null : p.getSource().getId()); s.setChartFilename(p.getChartImage()); // nguồn đề, ảnh biểu đồ
        s.setStudentAnswer(answer); // bài viết
        s.setWordCount(WritingSubmissionService.countActualCharacters(p.getNo(), answer)); // số ký tự → WritingSubmissionService.countActualCharacters() dòng 387
        s.setModelAnswer(p.getNo() <= 52 && p.getKeys1() != null && p.getKeys2() != null // câu 51/52 có đáp án ㉠/㉡
                ? "㉠ " + p.getKeys1() + "\n㉡ " + p.getKeys2() : p.getModelAnswer()); // còn lại: bài mẫu
        int maxScore = p.getNo() == 54 ? 50 : p.getNo() == 53 ? 30 : 10; // điểm tối đa câu
        s.setMaxScore(maxScore); // ghi điểm tối đa
        List<CriterionScore> scores = new ArrayList<>(); // điểm từng tiêu chí
        List<WritingCriterion> scored = criteria.scoredCriteria(p.getNo()); // tiêu chí tính điểm của câu (bảng writing_criteria) → WritingCriterionService.scoredCriteria() dòng 118
        if (scored.isEmpty()) scores.add(new CriterionScore("Tổng điểm", 0, maxScore)); // chưa có tiêu chí -> 1 mục tổng
        else for (WritingCriterion c : scored) scores.add(new CriterionScore(c.getTitle(), 0, c.getMaxScore())); // tên + điểm tối đa
        int total = 0; // tổng điểm câu
        for (CriterionScore cs : scores) { // chấm từng tiêu chí quanh tỉ lệ rate
            double r = Math.max(0, Math.min(1, rate - 0.08 + rnd.nextDouble() * 0.12)); // tỉ lệ đạt của tiêu chí
            cs.setScore((int) Math.round(cs.getMax() * r)); // điểm tiêu chí
            total += cs.getScore(); // cộng tổng
        }
        s.setCriteriaScores(scores); // ghi điểm tiêu chí
        s.setAiScore(total); s.setTotalScore(total); // điểm AI = tổng điểm
        s.setOverallFeedback(total >= maxScore * 0.7 ? "Bài viết đáp ứng tốt yêu cầu đề, bố cục rõ ràng; chú ý thêm độ chính xác của ngữ pháp và đuôi câu." // nhận xét theo mức
                : total >= maxScore * 0.45 ? "Bài viết đã có ý chính nhưng triển khai chưa đầy đủ; cần dùng từ vựng, ngữ pháp trung cấp đa dạng hơn." // mức trung bình
                : "Bài viết còn thiếu nhiều nội dung đề yêu cầu; hãy xem lại tiêu chí chấm và bài mẫu để luyện thêm."); // mức thấp
        s.setTitle(exam.getName() + " · Viết câu " + p.getNo()); s.setSource("Đề thi"); // tiêu đề, nguồn
        s.setSubmittedAt(attempt.getCompletedAt().format(FMT)); s.setStatus("submitted"); s.setDueDeadline("Đã nộp"); // lúc nộp, trạng thái đã chấm AI
        return s; // bài Viết
    }

    // Hàm phụ: nội dung bài viết của học viên (51/52: 2 chỗ trống; 53/54: bài mẫu của đề, không có thì câu mẫu chung)
    // [Luồng] Gọi từ: FullMockHistorySeeder.seedAttempt() dòng 182
    private static String answerText(WritingPrompt p) {
        if (p.getNo() <= 52) { // câu điền chỗ trống
            String k1 = firstKey(p.getKeys1(), "시간이 있으면 와 주십시오"); // đáp án ㉠ (lấy đáp án chấp nhận đầu tiên) → FullMockHistorySeeder.firstKey() dòng 267
            String k2 = firstKey(p.getKeys2(), "연락해 주시기 바랍니다"); // đáp án ㉡ → FullMockHistorySeeder.firstKey() dòng 267
            return "㉠ " + k1 + "\n㉡ " + k2; // định dạng như trang làm bài
        }
        String model = Objects.toString(p.getModelAnswer(), "").trim(); // bài mẫu
        return model.isEmpty() ? "최근 조사 결과에 따르면 이 문제는 점점 중요해지고 있다. 따라서 우리는 이에 대해 관심을 가지고 해결 방안을 찾아야 한다." : model; // không có bài mẫu -> đoạn văn chung
    }

    // Hàm phụ: lấy đáp án đầu tiên trong danh sách đáp án chấp nhận (phân tách bởi | hoặc xuống dòng)
    // [Luồng] Gọi từ: FullMockHistorySeeder.answerText() dòng 257, 258
    private static String firstKey(String keys, String fallback) {
        if (keys == null || keys.isBlank()) return fallback; // không có -> câu mặc định
        String first = keys.split("[|\n]")[0].trim(); // phần đầu
        return first.isEmpty() ? fallback : first; // rỗng -> câu mặc định
    }
}
