// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO điểm 1 lượt thi (Nghe/Đọc/Viết/tổng)
import com.hottopik.dto.ExamScoreDTO;
// Entity lượt thi đề
import com.hottopik.entity.exam.ExamAttempt;
// Entity lượt luyện tập
import com.hottopik.entity.exam.PracticeAttempt;
// Enum kỹ năng
import com.hottopik.entity.exam.Skill;
// Enum khung TOPIK I/II
import com.hottopik.entity.exam.Track;
// Repository lượt thi đề
import com.hottopik.repository.exam.ExamAttemptRepository;
// Repository lượt luyện tập
import com.hottopik.repository.exam.PracticeAttemptRepository;
// Đọc JSON câu được cộng điểm
import com.hottopik.service.exam.CheckedAnswers;
// Tính điểm thi
import com.hottopik.service.exam.ExamScoreCalculator;
// Service làm bài thi của học viên
import com.hottopik.service.exam.LearnerExamService;
// Định nghĩa 1 vị trí câu chuẩn
import com.hottopik.service.exam.QuestionTypeDef;
// Danh mục vị trí câu chuẩn
import com.hottopik.service.exam.QuestionTypeCatalog;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Định dạng ngày
import java.time.format.DateTimeFormatter;
// List, Map, LinkedHashMap, ArrayList...
import java.util.*;

// Service dữ liệu trang Tiến độ học tập của học viên: điểm các đề Full Mock (điểm cao nhất mỗi đề)
// và độ chính xác theo từng dạng câu. Dùng bởi LearnerController (trang Phân tích tiến độ)
@Service
// Mặc định chỉ đọc
@Transactional(readOnly = true)
public class ProgressService { // khai báo class ProgressService

    // Repository lượt thi đề
    private final ExamAttemptRepository examAttempts;
    // Repository lượt luyện tập
    private final PracticeAttemptRepository practiceAttempts;
    // Service làm bài thi (đọc lại bài đã làm để tính điểm)
    private final LearnerExamService learnerExamService;
    // Định dạng ngày dd/MM/yyyy
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    // Định dạng ngày giờ nộp bài trên biểu đồ Full Mock
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Constructor: Spring truyền các phụ thuộc vào
    // [Luồng] Constructor: Spring tự tạo bean ProgressService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public ProgressService(ExamAttemptRepository examAttempts,
                           PracticeAttemptRepository practiceAttempts, // practiceAttempts = lượt làm luyện tập
                           LearnerExamService learnerExamService) { // learnerExamService = service học viên đề thi
        this.examAttempts = examAttempts; // gán examAttempts do Spring truyền vào
        this.practiceAttempts = practiceAttempts; // gán practiceAttempts do Spring truyền vào
        this.learnerExamService = learnerExamService; // gán learnerExamService do Spring truyền vào
    }

    // ---- DTOs ----

    // 1 điểm trên biểu đồ Full Mock cũ: nhãn, ngày, số câu đúng, tổng, có điểm không
    public record MockScorePoint(String label, String date, int score, int total, boolean hasScore) {}

    // 1 cột biểu đồ chồng: 1 lượt Full Mock đã nộp (Nghe, Đọc, Viết, tổng), thứ tự lượt, lúc nộp và thời gian làm
    public record MockBarStat(
            Long attemptId, // attemptId = id lượt làm
            Long examId, // examId = id đề thi
            String examName, // examName = tên đề thi
            String shortName, // shortName = short tên
            String track, // track = track
            double listenScore, // listenScore = điểm nghe
            double readScore, // readScore = điểm đã đọc
            double writingScore, // writingScore = điểm bài viết
            double totalScore, // totalScore = điểm tổng
            String completedDate, // lúc nộp bài "dd/MM/yyyy HH:mm"
            int seq, // thứ tự lượt trong khung theo thời gian nộp (1 = sớm nhất); dùng sắp xếp / lọc Top N
            int examAttemptNo, // lần làm thứ mấy của CHÍNH đề này (1, 2, 3…)
            int examAttemptCount, // tổng số lần đã làm đề này; > 1 mới hiện "Lần n" trên biểu đồ
            long durationSeconds // thời gian làm bài (giây); 0 nếu không xác định
    ) {} // tiếp câu lệnh của dòng trên

    // Thống kê 1 dạng câu: mã, tên, kỹ năng, dải câu, số câu đã làm, số đúng, tổng, độ chính xác, link luyện tập
    public record TypeStat(
            String code, String name, Skill skill, String rangeLabel, // code = mã; name = tên; skill = kỹ năng; rangeLabel = range Label
            int done, int correct, int total, // done = done; correct = đúng; total = tổng
            double accuracy,        // 0..1
            String practiceUrl
    ) {} // tiếp câu lệnh của dòng trên

    // Toàn bộ dữ liệu trang tiến độ
    public record ProgressData(
            List<MockScorePoint> mockScores, // mockScores = mẫu Scores
            List<MockBarStat> topikIScores, // topikIScores = topik I Scores
            List<MockBarStat> topikIIScores, // topikIIScores = topik II Scores
            List<TypeStat> listeningTypes, // listeningTypes = listening dạng
            List<TypeStat> readingTypes, // readingTypes = reading dạng
            List<TypeStat> writingTypes // tiếp câu lệnh của dòng trên
    ) { // tiếp câu lệnh của dòng trên
        // Có điểm Full Mock nào (TOPIK I hoặc II) không
        public boolean hasAnyMockScores() {
            return (topikIScores != null && !topikIScores.isEmpty()) // trả kết quả của topikIScores.isEmpty()
                    || (topikIIScores != null && !topikIIScores.isEmpty()); // tiếp biểu thức của dòng trên
        }
    }

    // ---- Public API ----

    // ===== NẠP DỮ LIỆU TIẾN ĐỘ CỦA HỌC VIÊN =====
    // Gọi từ LearnerController; trả ProgressData cho template
    public ProgressData load(Long userId) {
        // Biểu đồ Full Mock cũ
        List<MockScorePoint> mockScores = buildMockScores(userId); // → ProgressService.buildMockScores() dòng 251
        // Biểu đồ cột chồng theo khung
        Map<String, List<MockBarStat>> barStats = buildMockBarStats(userId); // → ProgressService.buildMockBarStats() dòng 135
        // Thống kê mọi dạng câu
        List<TypeStat> all = buildTypeStats(userId); // → ProgressService.buildTypeStats() dòng 270
        // Tách theo kỹ năng
        List<TypeStat> listening = all.stream().filter(t -> t.skill() == Skill.LISTENING).toList();
        List<TypeStat> reading   = all.stream().filter(t -> t.skill() == Skill.READING).toList(); // reading = kết quả all.stream()
        List<TypeStat> writing   = all.stream().filter(t -> t.skill() == Skill.WRITING).toList(); // writing = kết quả all.stream()
        return new ProgressData(mockScores, barStats.get("TOPIK_I"), barStats.get("TOPIK_II"), listening, reading, writing); // trả kết quả của barStats.get()
    }

    // ---- Biểu đồ Cột chồng Full Mock (mọi lượt đã nộp, theo thời gian) ----

    // Hàm phụ: mỗi lượt Full Mock đã nộp -> 1 cột, giữ đúng thứ tự thời gian nộp (cũ trước), tách theo khung TOPIK I / II
    // [Luồng] Gọi từ: ProgressService.load() dòng 121
    private Map<String, List<MockBarStat>> buildMockBarStats(Long userId) {
        // Kết quả theo khung
        Map<String, List<MockBarStat>> map = new LinkedHashMap<>();
        map.put("TOPIK_I", new ArrayList<>()); // ghi khoá "TOPIK_I" vào map
        map.put("TOPIK_II", new ArrayList<>()); // ghi khoá "TOPIK_II" vào map
        if (userId == null) return map; // nếu userId chưa có -> dừng, trả kết quả

        // Các lượt Full Mock đã nộp (query đã sắp xếp theo completedAt tăng dần: lượt cũ trước)
        List<ExamAttempt> attempts = examAttempts.findCompletedFullMockByUser(userId); // → ExamAttemptRepository.findCompletedFullMockByUser() dòng 29
        if (attempts.isEmpty()) return map; // nếu attempts rỗng -> dừng, trả kết quả

        // Các đề Viết đã gửi Giáo viên chấm (ảnh hưởng cách tính điểm Viết)
        var sentByPrompt = learnerExamService.sentToTeacherByPrompt(userId); // → LearnerExamService.sentToTeacherByPrompt() dòng 344
        // Số lần đã làm của từng đề (đề làm nhiều lần mới đánh số "Lần n")
        Map<Long, Integer> timesPerExam = new java.util.HashMap<>();
        for (ExamAttempt a : attempts) timesPerExam.merge(a.getExam().getId(), 1, Integer::sum); // đếm theo id đề
        // Bộ đếm lần làm đang duyệt của từng đề
        Map<Long, Integer> seenPerExam = new java.util.HashMap<>();

        for (ExamAttempt a : attempts) { // duyệt từng lượt theo thời gian nộp
            try { // bắt lỗi cho khối lệnh bên dưới (lượt lỗi dữ liệu thì bỏ qua)
                // Đọc lại bài đã làm, các bài chấm Viết, các câu được cộng điểm, rồi tính điểm (ExamScoreCalculator.calculate)
                LearnerExamService.Paper paper = learnerExamService.result(userId, a.getId()); // → LearnerExamService.result() dòng 283
                var reviews = learnerExamService.writingReviews(userId, a.getId()); // các bài chấm Viết của lượt → LearnerExamService.writingReviews() dòng 322
                Map<String, String> credited = CheckedAnswers.read(a.getCreditedAnswersJson()); // các câu được cộng điểm → CheckedAnswers.read() dòng 15
                ExamScoreDTO score = ExamScoreCalculator.calculate(paper, reviews, credited, sentByPrompt); // điểm của lượt → ExamScoreCalculator.calculate() dòng 34

                // Đề
                var ex = a.getExam();
                // Khung
                String trackStr = ex.getTrack() == Track.TOPIK_I ? "TOPIK_I" : "TOPIK_II";
                // Tên ngắn cho trục biểu đồ (shortenExamName bên dưới)
                String shortName = shortenExamName(ex.getName(), ex.getTrack()); // → ProgressService.shortenExamName() dòng 234
                // Ngày giờ nộp
                String completedDate = a.getCompletedAt() != null ? a.getCompletedAt().format(DATE_TIME_FMT) : "";
                // Điểm Viết (không có -> 0)
                double writingScore = score.getWritingTotalScore() != null ? score.getWritingTotalScore() : 0.0;
                // Thứ tự lượt trong khung (theo thời gian nộp)
                int seq = map.get(trackStr).size() + 1;
                // Lần làm thứ mấy của chính đề này
                int examAttemptNo = seenPerExam.merge(ex.getId(), 1, Integer::sum);

                // Cột biểu đồ
                MockBarStat stat = new MockBarStat(
                        a.getId(), // id lượt (bấm cột -> trang kết quả)
                        ex.getId(), // id đề
                        ex.getName(), // tên đề đầy đủ
                        shortName, // tên ngắn
                        trackStr, // khung
                        score.getListenScore(), // điểm Nghe
                        score.getReadScore(), // điểm Đọc
                        writingScore, // điểm Viết
                        score.getTotalEarnedScore(), // điểm tổng
                        completedDate, // lúc nộp
                        seq, // thứ tự trong khung
                        examAttemptNo, // lần làm thứ mấy của đề
                        timesPerExam.getOrDefault(ex.getId(), 1), // tổng số lần làm đề này
                        durationSeconds(a) // thời gian làm bài → ProgressService.durationSeconds() dòng 206
                );
                map.get(trackStr).add(stat); // thêm cột vào khung tương ứng
            } catch (Exception ignored) { // lượt không tính được điểm -> bỏ qua
            }
        }

        return map; // trả map
    }

    // Hàm phụ: thời gian làm bài (giây) = tổng (thời gian quy định - giây còn lại) của từng phần trong đề.
    // Cột listening/reading/writing_seconds lưu GIÂY CÒN LẠI của phần đó; phần đang dở lúc nộp lấy remainingSeconds.
    // Thiếu số liệu thì lấy từ lúc bắt đầu đến lúc nộp.
    // [Luồng] Gọi từ: ProgressService.buildMockBarStats() dòng 192
    private static long durationSeconds(ExamAttempt a) {
        var ex = a.getExam(); // đề của lượt
        long used = 0; // tổng giây đã dùng
        boolean known = true; // đủ số liệu từng phần không
        for (Skill skill : LearnerExamService.availableSkills(ex)) { // các phần có trong đề → LearnerExamService.availableSkills() dòng 749
            int allotted = switch (skill) { // giây quy định của phần (mặc định như LearnerExamService.start)
                case LISTENING -> (ex.getListeningMinutes() > 0 ? ex.getListeningMinutes() : 60) * 60; // Nghe
                case READING -> (ex.getReadingMinutes() > 0 ? ex.getReadingMinutes() : 70) * 60; // Đọc
                case WRITING -> (ex.getWritingMinutes() > 0 ? ex.getWritingMinutes() : 50) * 60; // Viết
            };
            Integer left = skill == a.getCurrentSkill() ? Integer.valueOf(a.getRemainingSeconds()) // phần đang làm lúc nộp
                    : switch (skill) { // các phần khác: cột giây còn lại
                        case LISTENING -> a.getListeningSeconds(); // Nghe
                        case READING -> a.getReadingSeconds(); // Đọc
                        case WRITING -> a.getWritingSeconds(); // Viết
                    };
            if (left == null) { known = false; break; } // thiếu số liệu -> dùng mốc thời gian
            used += Math.max(0, allotted - left); // giây đã dùng của phần
        }
        if (known && used > 0) return used; // có số liệu từng phần -> dùng
        if (a.getStartedAt() != null && a.getCompletedAt() != null) { // có mốc bắt đầu và nộp
            return Math.max(0, java.time.Duration.between(a.getStartedAt(), a.getCompletedAt()).getSeconds()); // khoảng thời gian (không âm)
        }
        return 0; // không xác định
    }

    // Hàm phụ: rút gọn tên đề: lấy "Kỳ 12"/"Đề số 3"/"Test 5" nếu có; dài quá 16 ký tự thì cắt 14 + "…"
    // [Luồng] Gọi từ: ProgressService.buildMockBarStats() dòng 167
    private static String shortenExamName(String name, Track track) {
        if (name == null || name.isBlank()) return "Đề thi"; // nếu name chưa có hoặc name trống -> dừng, trả kết quả
        String trimmed = name.trim(); // trimmed = kết quả name.trim()
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("((?:Kỳ|Đề|Test)\\s*(?:số\\s*)?\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(trimmed); // m = java.util.regex.Pattern.compile("((?:Kỳ|Đề|Test)\…
        if (m.find()) { // nếu m.find()
            return m.group(1).trim(); // trả kết quả của m.group()
        }
        if (trimmed.length() > 16) { // nếu trimmed.length() > 16
            return trimmed.substring(0, 14) + "…"; // trả kết quả của trimmed.substring()
        }
        return trimmed; // trả trimmed
    }

    // ---- Biểu đồ Full Mock cũ (giữ tương thích) ----

    // Hàm phụ: mỗi lượt Full Mock -> 1 điểm "Full Mock n" (số câu đúng / tổng)
    // [Luồng] Gọi từ: ProgressService.load() dòng 119
    private List<MockScorePoint> buildMockScores(Long userId) {
        // Dùng JOIN FETCH để tránh LazyInitializationException khi đọc exam.kind
        List<ExamAttempt> attempts = examAttempts.findCompletedFullMockByUser(userId); // → ExamAttemptRepository.findCompletedFullMockByUser() dòng 29

        List<MockScorePoint> result = new ArrayList<>(); // result = tạo mới ArrayList<>
        int idx = 1; // idx = 1
        for (ExamAttempt a : attempts) { // duyệt từng a trong attempts
            String label = "Full Mock " + idx++; // label = "Full Mock " + idx++
            String date = a.getCompletedAt().format(DATE_FMT); // date = kết quả a.getCompletedAt()
            boolean hasScore = a.getTotal() > 0; // hasScore = kết quả a.getTotal()
            result.add(new MockScorePoint(label, date, a.getCorrect(), a.getTotal(), hasScore)); // gọi result.add()
        }
        return result; // trả result
    }

    // ---- Các dạng câu ----

    // Hàm phụ: cộng số câu đã làm / đúng theo mã dạng từ các lượt luyện tập, cho mọi dạng trong QuestionTypeCatalog
    // [Luồng] Gọi từ: ProgressService.load() dòng 123
    private List<TypeStat> buildTypeStats(Long userId) {
        // Lấy tất cả practice attempts đã hoàn thành của user
        List<PracticeAttempt> pas = practiceAttempts.findByUserIdAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId); // → PracticeAttemptRepository.findByUserIdAndCompletedAtIsNotNullOrderByCompletedAtDesc() dòng 23

        // Map typeCode -> (totalDone, totalCorrect)
        Map<String, int[]> statsMap = new LinkedHashMap<>();
        for (PracticeAttempt pa : pas) { // duyệt từng pa trong pas
            String code = pa.getTypeCode(); // code = kết quả pa.getTypeCode()
            statsMap.computeIfAbsent(code, k -> new int[2]); // gọi statsMap.computeIfAbsent()
            statsMap.get(code)[0] += pa.getTotal(); // gọi statsMap.get()
            statsMap.get(code)[1] += pa.getScore(); // gọi statsMap.get()
        }

        // Exam attempts cũng tính vào (theo typeCode của từng câu dùng score/total per question-type)
        // Lấy từ PracticeAttempt gắn với exam trước (practice đã đủ)

        // Mọi dạng câu chuẩn
        List<QuestionTypeDef> defs = QuestionTypeCatalog.all(); // → QuestionTypeCatalog.all() dòng 174
        List<TypeStat> result = new ArrayList<>(); // result = tạo mới ArrayList<>

        for (QuestionTypeDef def : defs) { // duyệt từng def trong defs
            // Số liệu của dạng (chưa làm -> 0, 0)
            int[] s = statsMap.getOrDefault(def.code(), new int[]{0, 0});
            int done    = s[0]; // done = s[0]
            int correct = s[1]; // correct = s[1]
            // Độ chính xác 0..1
            double acc  = done == 0 ? 0.0 : (double) correct / done;

            // Link luyện tập dạng này
            String practiceUrl = "/practice/prepare?typeCode=" + def.code();
            result.add(new TypeStat( // gọi result.add()
                    def.code(), def.name(), def.skill(), def.rangeLabel(), // gọi def.code() → QuestionTypeDef.rangeLabel() dòng 64
                    done, correct, done, acc, practiceUrl // tiếp câu lệnh của dòng trên
            ));
        }
        return result; // trả result
    }
}
