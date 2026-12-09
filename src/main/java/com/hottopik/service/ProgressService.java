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

    // Constructor: Spring truyền các phụ thuộc vào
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

    // 1 cột biểu đồ chồng: điểm cao nhất của 1 đề (Nghe, Đọc, Viết, tổng) + số lần làm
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
            String completedDate, // completedDate = ngày hoàn thành
            int attemptCount // tiếp câu lệnh của dòng trên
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
        List<MockScorePoint> mockScores = buildMockScores(userId);
        // Biểu đồ cột chồng theo khung
        Map<String, List<MockBarStat>> barStats = buildMockBarStats(userId);
        // Thống kê mọi dạng câu
        List<TypeStat> all = buildTypeStats(userId);
        // Tách theo kỹ năng
        List<TypeStat> listening = all.stream().filter(t -> t.skill() == Skill.LISTENING).toList();
        List<TypeStat> reading   = all.stream().filter(t -> t.skill() == Skill.READING).toList(); // reading = kết quả all.stream()
        List<TypeStat> writing   = all.stream().filter(t -> t.skill() == Skill.WRITING).toList(); // writing = kết quả all.stream()
        return new ProgressData(mockScores, barStats.get("TOPIK_I"), barStats.get("TOPIK_II"), listening, reading, writing); // trả kết quả của barStats.get()
    }

    // ---- Biểu đồ Cột chồng Full Mock (Điểm cao nhất theo từng đề) ----

    // Hàm phụ: với mỗi đề Full Mock đã làm, lấy lượt có tổng điểm cao nhất (bằng nhau -> lượt mới hơn)
    private Map<String, List<MockBarStat>> buildMockBarStats(Long userId) {
        // Kết quả theo khung
        Map<String, List<MockBarStat>> map = new LinkedHashMap<>();
        map.put("TOPIK_I", new ArrayList<>()); // ghi khoá "TOPIK_I" vào map
        map.put("TOPIK_II", new ArrayList<>()); // ghi khoá "TOPIK_II" vào map
        if (userId == null) return map; // nếu userId chưa có -> dừng, trả kết quả

        // Các lượt Full Mock đã nộp
        List<ExamAttempt> attempts = examAttempts.findCompletedFullMockByUser(userId);
        if (attempts.isEmpty()) return map; // nếu attempts rỗng -> dừng, trả kết quả

        // Gom lượt theo đề
        Map<Long, List<ExamAttempt>> grouped = new LinkedHashMap<>();
        for (ExamAttempt a : attempts) { // duyệt từng a trong attempts
            grouped.computeIfAbsent(a.getExam().getId(), k -> new ArrayList<>()).add(a); // gọi grouped.computeIfAbsent()
        }

        // Các đề Viết đã gửi Giáo viên chấm (ảnh hưởng cách tính điểm Viết)
        var sentByPrompt = learnerExamService.sentToTeacherByPrompt(userId);

        for (Map.Entry<Long, List<ExamAttempt>> entry : grouped.entrySet()) { // duyệt từng entry trong grouped.entrySet(
            // Các lượt của đề
            List<ExamAttempt> examAttemptsList = entry.getValue();
            int attemptCount = examAttemptsList.size(); // attemptCount = kết quả examAttemptsList.size()

            // Lượt tốt nhất và điểm của nó
            ExamAttempt bestAttempt = null;
            ExamScoreDTO bestScore = null; // bestScore = null

            for (ExamAttempt a : examAttemptsList) { // duyệt từng a trong examAttemptsList
                try { // bắt lỗi cho khối lệnh bên dưới
                    // Đọc lại bài đã làm, các bài chấm Viết, các câu được cộng điểm, rồi tính điểm (ExamScoreCalculator.calculate)
                    LearnerExamService.Paper paper = learnerExamService.result(userId, a.getId());
                    var reviews = learnerExamService.writingReviews(userId, a.getId()); // reviews = kết quả learnerExamService.writingReviews()
                    Map<String, String> credited = CheckedAnswers.read(a.getCreditedAnswersJson()); // credited = kết quả a.getCreditedAnswersJson()
                    ExamScoreDTO score = ExamScoreCalculator.calculate(paper, reviews, credited, sentByPrompt); // score = ExamScoreCalculator.calculate(paper, reviews, cre…

                    // Điểm cao hơn, hoặc bằng nhưng lượt mới hơn -> chọn
                    if (bestScore == null || score.getTotalEarnedScore() > bestScore.getTotalEarnedScore()
                            || (Double.compare(score.getTotalEarnedScore(), bestScore.getTotalEarnedScore()) == 0 // tiếp biểu thức của dòng trên
                            && (bestAttempt == null || a.getCompletedAt().isAfter(bestAttempt.getCompletedAt())))) { // tiếp biểu thức của dòng trên
                        bestAttempt = a; // cập nhật bestAttempt
                        bestScore = score; // cập nhật bestScore
                    }
                } catch (Exception ignored) { // nếu gặp lỗi Exception
                }
            }

            if (bestAttempt != null && bestScore != null) { // nếu bestAttempt có giá trị và bestScore có giá trị
                // Đề
                var ex = bestAttempt.getExam();
                // Khung
                String trackStr = ex.getTrack() == Track.TOPIK_I ? "TOPIK_I" : "TOPIK_II";
                // Tên ngắn cho trục biểu đồ (shortenExamName bên dưới)
                String shortName = shortenExamName(ex.getName(), ex.getTrack());
                // Ngày nộp
                String completedDate = bestAttempt.getCompletedAt() != null
                        ? bestAttempt.getCompletedAt().format(DATE_FMT) : ""; // tiếp biểu thức của dòng trên
                // Điểm Viết (không có -> 0)
                double writingScore = bestScore.getWritingTotalScore() != null ? bestScore.getWritingTotalScore() : 0.0;

                // Cột biểu đồ
                MockBarStat stat = new MockBarStat(
                        bestAttempt.getId(), // gọi bestAttempt.getId()
                        ex.getId(), // gọi ex.getId()
                        ex.getName(), // gọi ex.getName()
                        shortName, // tiếp câu lệnh của dòng trên
                        trackStr, // tiếp câu lệnh của dòng trên
                        bestScore.getListenScore(), // gọi bestScore.getListenScore()
                        bestScore.getReadScore(), // gọi bestScore.getReadScore()
                        writingScore, // tiếp câu lệnh của dòng trên
                        bestScore.getTotalEarnedScore(), // gọi bestScore.getTotalEarnedScore()
                        completedDate, // tiếp câu lệnh của dòng trên
                        attemptCount // tiếp câu lệnh của dòng trên
                );
                map.get(trackStr).add(stat); // gọi map.get()
            }
        }

        return map; // trả map
    }

    // Hàm phụ: rút gọn tên đề: lấy "Kỳ 12"/"Đề số 3"/"Test 5" nếu có; dài quá 16 ký tự thì cắt 14 + "…"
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
    private List<MockScorePoint> buildMockScores(Long userId) {
        // Dùng JOIN FETCH để tránh LazyInitializationException khi đọc exam.kind
        List<ExamAttempt> attempts = examAttempts.findCompletedFullMockByUser(userId);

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
    private List<TypeStat> buildTypeStats(Long userId) {
        // Lấy tất cả practice attempts đã hoàn thành của user
        List<PracticeAttempt> pas = practiceAttempts.findByUserIdAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId);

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
        List<QuestionTypeDef> defs = QuestionTypeCatalog.all();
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
                    def.code(), def.name(), def.skill(), def.rangeLabel(), // gọi def.code()
                    done, correct, done, acc, practiceUrl // tiếp câu lệnh của dòng trên
            ));
        }
        return result; // trả result
    }
}
