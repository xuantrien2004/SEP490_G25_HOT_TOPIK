// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Kiểu đích khi đọc JSON generic
import com.fasterxml.jackson.core.type.TypeReference;
// Đọc/ghi JSON
import com.fasterxml.jackson.databind.ObjectMapper;
// Entity đề thi: PracticeAttempt, Question, QuestionGroup, ExamSource, Skill, Track, QuestionStatus...
import com.hottopik.entity.exam.*;
// Repository lượt luyện tập (dbo.practice_attempts)
import com.hottopik.repository.exam.PracticeAttemptRepository;
// Repository câu hỏi
import com.hottopik.repository.exam.QuestionRepository;
// Danh mục vị trí câu chuẩn
import com.hottopik.service.exam.QuestionTypeCatalog;
// Định nghĩa 1 dạng câu
import com.hottopik.service.exam.QuestionTypeDef;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Khoảng thời gian
import java.time.Duration;
// Ngày giờ
import java.time.LocalDateTime;
// List, Map, Set, Optional, Collections, Comparator...
import java.util.*;
// Gom stream
import java.util.stream.Collectors;

// Service luyện tập theo dạng câu (Nghe/Đọc): danh mục dạng + tiến độ, bắt đầu lượt (chọn câu từ ngân hàng),
// lưu tạm, kiểm tra từng câu, nộp và chấm, kết quả, làm lại, lịch sử.
// Dùng bởi PracticeController (học viên), RoadmapController / LearnerController (bài Lộ trình, Hôm nay)
@Service
public class PracticeService { // khai báo class PracticeService

    // 1 câu hiển thị: id, số thứ tự, đề, 4 phương án, đáp án, giải thích, đoạn văn, script, link audio/ảnh, gốc link media, số câu gốc
    public record QuestionView(Long id, int no, String prompt, List<String> options, int answer,
                               String explanation, String passage, String script, String audio, String image, // explanation = giải thích; passage = đoạn văn; script = lời thoại; audio = âm thanh; image = ảnh
                               String mediaBase, int originalNo) { // mediaBase = media Base; originalNo = số gốc
        // Constructor rút gọn: số câu gốc = số thứ tự
        public QuestionView(Long id, int no, String prompt, List<String> options, int answer,
                            String explanation, String passage, String script, String audio, String image, // explanation = giải thích; passage = đoạn văn; script = lời thoại; audio = âm thanh; image = ảnh
                            String mediaBase) { // mediaBase = media Base
            this(id, no, prompt, options, answer, explanation, passage, script, audio, image, mediaBase, no); // gọi hàm this()
        }
    }
    // 1 câu ở trang kết quả: câu, đáp án đã chọn, đúng không
    public record AnswerView(QuestionView question, Integer selected, boolean correct) {}
    // Trang kết quả: lượt, dạng, các câu, thời gian làm, lịch sử cùng dạng
    public record ResultView(PracticeAttempt attempt, QuestionTypeDef type, List<AnswerView> answers,
                             String duration, List<PracticeAttempt> history) {} // tiếp câu lệnh của dòng trên
    // Tóm tắt 1 dạng: số câu sẵn có, số lượt đã làm, % cao nhất, % gần nhất
    public record TypeSummary(QuestionTypeDef type, long available, long completed, Integer bestPercent,
                              Integer latestPercent) {} // tiếp câu lệnh của dòng trên

    // Bộ đọc/ghi JSON
    private static final ObjectMapper JSON = new ObjectMapper();

    // Repository câu hỏi
    private final QuestionRepository questions;
    // Repository lượt luyện tập
    private final PracticeAttemptRepository attempts;
    // Repository đề Viết (đếm đề Viết sẵn có)
    private final com.hottopik.repository.exam.WritingPromptRepository writingPrompts;
    // Service bài Viết (bài đã nộp của học viên)
    private final WritingSubmissionService writingSubmissions;

    // Service Xu (không bắt buộc)
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CoinService coinService; // service xu

    // Constructor: Spring truyền các phụ thuộc vào
    // [Luồng] Constructor: Spring tự tạo bean PracticeService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public PracticeService(QuestionRepository questions,
                           PracticeAttemptRepository attempts, // attempts = lượt làm
                           com.hottopik.repository.exam.WritingPromptRepository writingPrompts, // writingPrompts = bài viết Prompts
                           WritingSubmissionService writingSubmissions) { // writingSubmissions = bài viết Submissions
        this.questions = questions; // gán questions do Spring truyền vào
        this.attempts = attempts; // gán attempts do Spring truyền vào
        this.writingPrompts = writingPrompts; // gán writingPrompts do Spring truyền vào
        this.writingSubmissions = writingSubmissions; // gán writingSubmissions do Spring truyền vào
    }

    // ===== TÓM TẮT CÁC DẠNG CỦA 1 KHUNG + KỸ NĂNG =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<TypeSummary> summaries(Long userId, Track track, Skill skill) { // hàm summaries: summaries (trả List<TypeSummary>)
        return QuestionTypeCatalog.forTrackAndSkill(track, skill).stream().map(type -> { // trả QuestionTypeCatalog.forTrackAndSkill(track, skill… → QuestionTypeCatalog.forTrackAndSkill() dòng 199
            // Kho câu (Viết không có kho trắc nghiệm)
            List<Question> pool = type.isWriting() ? List.of() : pool(type); // → PracticeService.pool() dòng 615
            // Các lượt đã nộp của dạng (mới nhất trước)
            List<PracticeAttempt> history = userId == null ? List.of()
                    : attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId, type.code()); // tiếp biểu thức của dòng trên → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() dòng 17
            // % cao nhất và % gần nhất
            Integer best = history.stream().mapToInt(a -> percent(a.getScore(), a.getTotal())).max().stream().boxed().findFirst().orElse(null); // → PracticeService.percent() dòng 657
            Integer latest = history.isEmpty() ? null : percent(history.get(0).getScore(), history.get(0).getTotal()); // latest = kết quả history.isEmpty() → PracticeService.percent() dòng 657
            return new TypeSummary(type, pool.size(), history.size(), best, latest); // trả kết quả của pool.size()
        }).toList(); // ra danh sách
    }

    // ===== TÓM TẮT MỌI DẠNG (KHÔNG CÓ EMAIL) =====
    // [Luồng] Gọi từ: PracticeController.practiceIndex() dòng 124, PracticeController.preparePractice() dòng 211, PracticeController.startPractice() dòng 338
    @Transactional(readOnly = true)
    public List<TypeSummary> allSummaries(Long userId) { // hàm allSummaries: tất cả Summaries (trả List<TypeSummary>)
        return allSummaries(userId, null); // trả allSummaries(userId, null) → PracticeService.allSummaries() dòng 116
    }

    // ===== TÓM TẮT MỌI DẠNG =====
    // Danh mục dạng luôn lấy từ catalog nên vẫn có dạng để hiển thị dù ngân hàng chưa có câu.
    // Nghe/Đọc: đếm pool hợp lệ và lịch sử PracticeAttempt; Viết: lấy WritingPrompt ACTIVE và bài đã nộp theo userId.
    // best/latest là phần trăm đã tính ở server; available chỉ hỗ trợ kiểm tra khả dụng, không bắt buộc hiện số lượng kho.
    // Gọi từ PracticeController (trang Luyện tập)
    @Transactional(readOnly = true)
    public List<TypeSummary> allSummaries(Long userId, String email) { // hàm allSummaries: tất cả Summaries (trả List<TypeSummary>)
        return QuestionTypeCatalog.all().stream().map(type -> { // trả QuestionTypeCatalog.all() dòng 174.stream().map(type -> {
            if (type.isWriting()) { // nếu type.isWriting()
                // Số câu Viết (51..54)
                int qNo = type.numbers().get(0);
                // Số đề Viết ACTIVE của câu này
                long available = writingPrompts != null
                        ? writingPrompts.findByNoAndStatusOrderByIdDesc(qNo, QuestionStatus.ACTIVE).size() // tiếp biểu thức của dòng trên → WritingPromptRepository.findByNoAndStatusOrderByIdDesc() dòng 19
                        : 0; // tiếp biểu thức của dòng trên
                // Bài Viết đã nộp của học viên cho câu này
                List<com.hottopik.dto.WritingSubmissionDTO> mySubs = (email != null && writingSubmissions != null)
                        ? writingSubmissions.getSubmissionsByLearner(userId).stream().filter(s -> s.getQuestionNo() == qNo).toList() // tiếp biểu thức của dòng trên → WritingSubmissionService.getSubmissionsByLearner() dòng 79
                        : List.of(); // tiếp biểu thức của dòng trên
                long completed = mySubs.size(); // completed = kết quả mySubs.size()
                Integer latestPercent = null; // latestPercent = null
                Integer bestPercent = null; // bestPercent = null
                if (!mySubs.isEmpty()) { // nếu !mySubs rỗng
                    // % mỗi bài = điểm / điểm tối đa (53: 30, 54: 50, khác 10)
                    List<Integer> percents = mySubs.stream().map(s -> {
                        int score = s.getTotalScore() != null ? s.getTotalScore() : (s.getAiScore() != null ? s.getAiScore() : 0); // score = kết quả s.getTotalScore()
                        int max = s.getMaxScore() > 0 ? s.getMaxScore() : (qNo == 53 ? 30 : (qNo == 54 ? 50 : 10)); // max = kết quả s.getMaxScore()
                        return percent(score, max); // trả percent(score, max) → PracticeService.percent() dòng 657
                    }).toList(); // ra danh sách
                    latestPercent = percents.get(0); // cập nhật latestPercent
                    bestPercent = percents.stream().max(Integer::compareTo).orElse(null); // cập nhật bestPercent
                }
                // Dạng Viết trả best/latest = null (template không hiện %)
                return new TypeSummary(type, available, completed, null, null);
            }
            // Nghe / Đọc
            List<Question> pool = pool(type); // → PracticeService.pool() dòng 615
            List<PracticeAttempt> history = userId == null ? List.of() // history = userId == null ? List.of()
                    : attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId, type.code()); // tiếp biểu thức của dòng trên → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() dòng 17
            Integer best = history.stream().mapToInt(a -> percent(a.getScore(), a.getTotal())).max().stream().boxed().findFirst().orElse(null); // best = kết quả history.stream() → PracticeService.percent() dòng 657
            Integer latest = history.isEmpty() ? null : percent(history.get(0).getScore(), history.get(0).getTotal()); // latest = kết quả history.isEmpty() → PracticeService.percent() dòng 657
            return new TypeSummary(type, pool.size(), history.size(), best, latest); // trả kết quả của pool.size()
        }).toList(); // ra danh sách
    }

    // ===== BẮT ĐẦU LƯỢT (SỐ CÂU MẶC ĐỊNH) =====
    // [Luồng] Gọi từ: PracticeController.startPractice() dòng 356
    @Transactional
    public PracticeAttempt start(Long userId, String email, String typeCode) { // hàm start: bắt đầu (trả PracticeAttempt)
        return start(userId, email, typeCode, 0); // trả start(userId, email, typeCode, 0) → PracticeService.start() dòng 170
    }

    // ===== BẮT ĐẦU LƯỢT LUYỆN DẠNG CÂU =====
    // Gọi từ PracticeController.startPractice()
    // - Không áp dụng cho dạng Viết (ném IllegalArgumentException).
    // - Lấy pool câu ACTIVE của dạng, loại các câu đang nằm trong lượt làm dở có hoạt động.
    // - Nhóm câu theo nhóm (đoạn văn / file nghe chung) để giữ trọn ngữ cảnh.
    // - Ưu tiên nhóm chưa từng làm, thiếu mới lấy nhóm đã làm; xáo trộn thứ tự.
    // - Lưu dbo.practice_attempts với danh sách id câu "101,102,103...".
    @Transactional
    public PracticeAttempt start(Long userId, String email, String typeCode, int questionCount) { // hàm start: bắt đầu (trả PracticeAttempt)
        // Không có người dùng -> từ chối (khách phải đăng nhập)
        if (userId == null) {
            throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        }
        // Dạng câu (type() bên dưới)
        QuestionTypeDef type = type(typeCode); // → PracticeService.type() dòng 651
        if (type.isWriting()) throw new IllegalArgumentException("Dạng Viết được làm trong khu vực luyện Viết."); // nếu type.isWriting() -> báo lỗi → QuestionTypeDef.isWriting() dòng 46
        // Kho câu của dạng
        List<Question> available = pool(type); // → PracticeService.pool() dòng 615
        if (available.isEmpty()) throw new IllegalStateException("Ngân hàng câu hỏi chưa có câu hỏi đang hoạt động cho dạng " + type.name() + " (" + typeCode + "). Vui lòng liên hệ Content Manager hoặc nạp đề."); // nếu available rỗng -> báo lỗi

        // Số câu mặc định của dạng
        int defaultCount = type.requiredCount(); // → QuestionTypeDef.requiredCount() dòng 27
        // Số câu muốn làm (không nhỏ hơn mặc định)
        int targetCount = (questionCount <= defaultCount) ? defaultCount : questionCount;
        // Số câu mỗi khối (dạng dùng chung đoạn văn có nhiều câu)
        int blockSize = type.blocks().isEmpty() ? 1 : type.blocks().get(0).size();
        // Số khối cần lấy
        int blocksNeeded = (int) Math.ceil((double) targetCount / blockSize);

        // Khong lay cac cau o lan dang lam do (completedAt is null va co hoat dong)
        List<PracticeAttempt> pendingAttempts = attempts.findByUserIdAndTypeCodeAndCompletedAtIsNullOrderByIdDesc(userId, typeCode); // → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNullOrderByIdDesc() dòng 19
        Set<Long> pendingQuestionIds = pendingAttempts.stream() // pendingQuestionIds = kết quả pendingAttempts.stream()
                .filter(this::hasActivity) // lọc phần tử → PracticeService.hasActivity() dòng 604
                .flatMap(a -> parseIds(a.getQuestionIds()).stream()).collect(Collectors.toSet()); // gọi tiếp flatMap() → PracticeService.parseIds() dòng 660

        // Kho ứng viên = kho trừ câu đang làm dở (nếu trừ hết thì dùng cả kho)
        List<Question> candidatePool = available.stream()
                .filter(q -> !pendingQuestionIds.contains(q.getId())) // lọc phần tử
                .toList(); // ra danh sách
        if (candidatePool.isEmpty()) { // nếu candidatePool rỗng
            candidatePool = available; // cập nhật candidatePool
        }

        // Câu đã làm trong các lượt đã nộp
        Set<Long> seen = attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId, typeCode) // → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() dòng 17
                .stream().flatMap(a -> parseIds(a.getQuestionIds()).stream()).collect(Collectors.toSet()); // tạo stream → PracticeService.parseIds() dòng 660
        // Gom câu theo nhóm câu và theo nguồn đề
        Map<Long, List<Question>> byGroup = candidatePool.stream().collect(Collectors.groupingBy(q -> q.getGroup().getId()));
        Map<Long, List<Question>> bySource = candidatePool.stream().collect(Collectors.groupingBy(q -> q.getSource().getId())); // bySource = kết quả candidatePool.stream()

        // Mọi nhóm khớp 1 khối số câu của dạng
        List<List<Question>> allMatchingGroups = new ArrayList<>();
        for (List<Integer> block : type.blocks()) { // duyệt từng block trong type.blocks(
            // Các số câu của khối
            Set<Integer> blockNumbers = new HashSet<>(block);
            // Nhóm câu chứa đủ các số câu của khối -> lấy đúng các câu đó, sắp theo số câu
            List<List<Question>> matchingGroups = byGroup.values().stream()
                    .filter(group -> group.stream().map(Question::getOriginalNo).collect(Collectors.toSet()).containsAll(blockNumbers)) // lọc phần tử
                    .map(group -> group.stream().filter(q -> blockNumbers.contains(q.getOriginalNo())) // chuyển đổi từng phần tử
                            .sorted(Comparator.comparingInt(Question::getOriginalNo)).toList()) // sắp xếp
                    .filter(group -> group.stream().map(Question::getOriginalNo).distinct().count() == block.size()) // lọc phần tử
                    .collect(Collectors.toCollection(ArrayList::new)); // gom kết quả
            // Đọc nhiều câu: cho phép ghép các câu lẻ (nhóm 1 câu) cùng nguồn đề thành 1 khối
            if (type.skill() == Skill.READING && block.size() > 1) {
                bySource.values().stream() // lấy các nhóm câu theo từng nguồn đề
                        .map(source -> source.stream().filter(q -> blockNumbers.contains(q.getOriginalNo())) // chuyển đổi từng phần tử
                                .sorted(Comparator.comparingInt(Question::getOriginalNo)).toList()) // sắp xếp
                        .filter(group -> group.size() == block.size() // lọc phần tử
                                && group.stream().map(Question::getOriginalNo).distinct().count() == block.size() // tiếp biểu thức của dòng trên
                                && group.stream().allMatch(q -> q.getGroup().getSize() == 1)) // tiếp biểu thức của dòng trên
                        .forEach(matchingGroups::add); // xử lý từng phần tử
            }
            allMatchingGroups.addAll(matchingGroups); // gọi allMatchingGroups.addAll()
        }
        // Không có khối nào đủ
        if (allMatchingGroups.isEmpty()) {
            throw new IllegalStateException("Dạng câu này hiện chưa có bài luyện đầy đủ. Bạn có thể chọn dạng câu khác."); // báo lỗi: Dạng câu này hiện chưa có bài luyện đầy đủ. Bạn c…
        }

        // Tách nhóm chưa làm / đã làm, xáo trộn từng loại
        List<List<Question>> unseenGroups = allMatchingGroups.stream()
                .filter(group -> group.stream().noneMatch(q -> seen.contains(q.getId()))) // lọc phần tử
                .collect(Collectors.toCollection(ArrayList::new)); // gom kết quả
        List<List<Question>> seenGroups = allMatchingGroups.stream() // seenGroups = kết quả allMatchingGroups.stream()
                .filter(group -> group.stream().anyMatch(q -> seen.contains(q.getId()))) // lọc phần tử
                .collect(Collectors.toCollection(ArrayList::new)); // gom kết quả
        Collections.shuffle(unseenGroups); // tiếp câu lệnh của dòng trên
        Collections.shuffle(seenGroups); // xáo trộn thứ tự nhóm câu đã gặp

        // Chọn nhóm chưa làm trước (không trùng nhóm)
        List<List<Question>> chosenGroups = new ArrayList<>();
        Set<Long> usedGroupIds = new HashSet<>(); // usedGroupIds = tạo mới HashSet<>
        for (List<Question> grp : unseenGroups) { // duyệt từng grp trong unseenGroups
            if (chosenGroups.size() >= blocksNeeded) break; // nếu chosenGroups.size() >= blocksNeeded -> thoát vòng lặp
            long gid = grp.get(0).getGroup().getId(); // gid = kết quả grp.get()
            if (usedGroupIds.contains(gid)) continue; // nếu usedGroupIds.contains(gid) -> bỏ qua
            usedGroupIds.add(gid); // gọi usedGroupIds.add()
            chosenGroups.add(grp); // gọi chosenGroups.add()
        }
        // Neu da het cau chua lam trong ngan hang, lay cac nhom tu cac lan da lam khac nhau va tron ngau nhien
        if (chosenGroups.size() < blocksNeeded) {
            for (List<Question> grp : seenGroups) { // duyệt từng grp trong seenGroups
                if (chosenGroups.size() >= blocksNeeded) break; // nếu chosenGroups.size() >= blocksNeeded -> thoát vòng lặp
                long gid = grp.get(0).getGroup().getId(); // gid = kết quả grp.get()
                if (usedGroupIds.contains(gid)) continue; // nếu usedGroupIds.contains(gid) -> bỏ qua
                usedGroupIds.add(gid); // gọi usedGroupIds.add()
                chosenGroups.add(grp); // gọi chosenGroups.add()
            }
        }
        // Xao tron thu tu cac nhom de khong bi trung lap nguyen de/thu tu cu
        Collections.shuffle(chosenGroups);

        // Ghép các nhóm thành danh sách câu (dừng khi đủ số câu)
        List<Question> selected = new ArrayList<>();
        for (List<Question> grp : chosenGroups) { // duyệt từng grp trong chosenGroups
            if (selected.size() >= targetCount) break; // nếu selected.size() >= targetCount -> thoát vòng lặp
            selected.addAll(grp); // gọi selected.addAll()
        }
        // Số câu mặc định mà không đủ -> lỗi
        if (targetCount == defaultCount && selected.size() != defaultCount) {
            throw new IllegalStateException("Dạng câu này hiện chưa có bài luyện đầy đủ. Bạn có thể chọn dạng câu khác."); // báo lỗi: Dạng câu này hiện chưa có bài luyện đầy đủ. Bạn c…
        }
        if (selected.isEmpty()) { // nếu selected rỗng
            throw new IllegalStateException("Ngân hàng câu hỏi chưa đủ câu cho dạng này. Vui lòng chọn số câu nhỏ hơn."); // báo lỗi: Ngân hàng câu hỏi chưa đủ câu cho dạng này. Vui l…
        }
        // Dạng 1 câu/khối -> cắt đúng số câu
        if (blockSize == 1 && selected.size() > targetCount) {
            selected = new ArrayList<>(selected.subList(0, targetCount)); // cập nhật selected
        }

        // Lưu lượt mới
        PracticeAttempt attempt = new PracticeAttempt();
        attempt.setUserId(userId); // gọi attempt.setUserId()
        attempt.setUserEmail(email); // gọi attempt.setUserEmail()
        attempt.setTrack(type.track()); // gọi attempt.setTrack()
        attempt.setSkill(type.skill()); // gọi attempt.setSkill()
        attempt.setTypeCode(type.code()); // gọi attempt.setTypeCode()
        attempt.setQuestionIds(selected.stream().map(q -> q.getId().toString()).collect(Collectors.joining(","))); // gọi attempt.setQuestionIds()
        attempt.setTotal(selected.size()); // gọi attempt.setTotal()
        attempt.setAnswersJson("{}"); // gọi attempt.setAnswersJson()
        attempt.setScore(0); // gọi attempt.setScore()
        return attempts.save(attempt); // trả kết quả của attempts.save()
    }

    // ===== LÀM LẠI ĐÚNG BÀI LUYỆN TẬP NÀY =====
    // Giữ nguyên danh sách câu hỏi cũ để học viên ôn tập kiểm tra lại kiến thức.
    // Tìm lượt cũ theo cả ID và userId, sao chép danh sách câu sang lượt mới; đáp án và điểm bắt đầu rỗng/0.
    // [Luồng] Gọi từ: PracticeController.retryPractice() dòng 387
    @Transactional
    public PracticeAttempt retry(Long userId, String email, Long attemptId) { // hàm retry: thử lại (trả PracticeAttempt)
        if (userId == null) { // nếu userId chưa có
            throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        }
        // Lượt cũ phải thuộc user
        PracticeAttempt original = attempts.findByIdAndUserId(attemptId, userId) // → PracticeAttemptRepository.findByIdAndUserId() dòng 29
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bài làm cần làm lại.")); // không có thì báo lỗi

        // Lượt mới với cùng danh sách câu
        PracticeAttempt newAttempt = new PracticeAttempt();
        newAttempt.setUserId(userId); // gọi newAttempt.setUserId()
        newAttempt.setUserEmail(email); // gọi newAttempt.setUserEmail()
        newAttempt.setTrack(original.getTrack()); // gọi newAttempt.setTrack()
        newAttempt.setSkill(original.getSkill()); // gọi newAttempt.setSkill()
        newAttempt.setTypeCode(original.getTypeCode()); // gọi newAttempt.setTypeCode()
        newAttempt.setQuestionIds(original.getQuestionIds()); // gọi newAttempt.setQuestionIds()
        newAttempt.setTotal(original.getTotal()); // gọi newAttempt.setTotal()
        newAttempt.setAnswersJson("{}"); // gọi newAttempt.setAnswersJson()
        newAttempt.setScore(0); // gọi newAttempt.setScore()
        return attempts.save(newAttempt); // trả kết quả của attempts.save()
    }

    // ===== LƯU TẠM (KHÔNG CỜ, KHÔNG TẠM DỪNG) =====
    // [Luồng] Gọi từ: PracticeController.savePractice() dòng 575, PracticeController.pausePractice() dòng 637, CoinService.earnCoins() dòng 136, CoinService.redeemFullMockExam() dòng 303, CoinService.deductCoins() dòng 335, 337 …
    @Transactional
    public PracticeAttempt save(Long userId, Long attemptId, Map<String, String> submitted, int elapsedSeconds) { // hàm save: lưu (trả PracticeAttempt)
        return save(userId, attemptId, submitted, List.of(), elapsedSeconds, false); // trả save(userId, attemptId, submitted, List.of(), ela… → PracticeService.save() dòng 350
    }

    // ===== LƯU TẠM (KÈM CỜ "CHƯA CHẮC") =====
    // [Luồng] Gọi từ: PracticeController.savePractice() dòng 575, PracticeController.pausePractice() dòng 637, CoinService.earnCoins() dòng 136, CoinService.redeemFullMockExam() dòng 303, CoinService.deductCoins() dòng 335, 337 …
    @Transactional
    public PracticeAttempt save(Long userId, Long attemptId, Map<String, String> submitted, List<String> flags, int elapsedSeconds) { // hàm save: lưu (trả PracticeAttempt)
        return save(userId, attemptId, submitted, flags, elapsedSeconds, false); // trả save(userId, attemptId, submitted, flags, elapsed… → PracticeService.save() dòng 350
    }

    // ===== LƯU TẠM ĐÁP ÁN / TẠM DỪNG =====
    // Gọi từ PracticeController khi tự lưu hoặc bấm Thoát; pause + chưa làm gì -> xóa lượt, trả null
    @Transactional
    public PracticeAttempt save(Long userId, Long attemptId, Map<String, String> submitted, List<String> flags, int elapsedSeconds, boolean pause) { // hàm save: lưu (trả PracticeAttempt)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        // Khóa lượt của user (SELECT ... FOR UPDATE)
        PracticeAttempt attempt = attempts.findOwnedForUpdate(attemptId, userId) // → PracticeAttemptRepository.findOwnedForUpdate() dòng 27
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lượt luyện tập.")); // không có thì báo lỗi
        // Đã nộp -> không đổi
        if (attempt.getCompletedAt() != null) return attempt;

        // Id câu trong lượt
        List<Long> ids = parseIds(attempt.getQuestionIds()); // → PracticeService.parseIds() dòng 660
        // Đáp án hợp lệ
        Map<String, Integer> answers = new LinkedHashMap<>();
        // Đáp án đã khóa khi bấm Kiểm tra (ưu tiên hơn đáp án gửi lên)
        Map<String, String> checked = com.hottopik.service.exam.CheckedAnswers.read(attempt.getCheckedAnswersJson());
        for (Long id : ids) { // duyệt từng id trong ids
            // Giá trị: đã khóa > "id" > "answer_id"
            String raw = checked.getOrDefault(String.valueOf(id), submitted.get(String.valueOf(id)));
            if (raw == null) raw = submitted.get("answer_" + id); // nếu raw chưa có
            Integer selected = null; // selected = null
            try { if (raw != null) selected = Integer.parseInt(raw); } catch (NumberFormatException ignored) { } // tiếp câu lệnh của dòng trên
            // Chỉ nhận 1..4
            if (selected != null && selected >= 1 && selected <= 4) answers.put(id.toString(), selected);
        }

        // Cờ "Chưa chắc" hợp lệ: id thuộc lượt, không trùng
        List<String> validFlags = flags != null ? flags.stream()
                .filter(f -> f != null && !f.isBlank()) // lọc phần tử
                .filter(f -> { // lọc phần tử
                    try { return ids.contains(Long.parseLong(f.trim())); } catch (Exception ex) { return false; } // tiếp câu lệnh của dòng trên
                })
                .distinct().toList() : List.of(); // bỏ trùng

        // CHỈ khi người dùng THOÁT / TẠM DỪNG (pause == true) mà chưa làm câu nào và không có cờ Chưa chắc thì mới xóa lượt
        if (pause && answers.isEmpty() && validFlags.isEmpty()) {
            attempts.delete(attempt); // gọi attempts.delete()
            return null; // trả null
        }

        // Lưu đáp án, cờ, thời gian đã làm
        attempt.setAnswersJson(writeJson(answers)); // → PracticeService.writeJson() dòng 666
        attempt.setFlagsJson(writeJson(validFlags)); // gọi attempt.setFlagsJson() → PracticeService.writeJson() dòng 666
        if (elapsedSeconds > 0) { // nếu elapsedSeconds > 0
            attempt.setElapsedSeconds(elapsedSeconds); // gọi attempt.setElapsedSeconds()
        }
        return attempts.saveAndFlush(attempt); // trả kết quả của attempts.saveAndFlush()
    }

    // ===== NỘP BÀI (KHÔNG THỜI GIAN) =====
    // Chấm ở server trên questionIds đã lưu, không tin danh sách câu/điểm client gửi lên.
    // Chỉ nhận lựa chọn 1..4; câu trống/giá trị sai coi như chưa trả lời. Mỗi câu đúng cộng 1.
    // answersJson lưu lựa chọn, score lưu số đúng, completedAt khóa trạng thái đã nộp; gọi nộp lại trả kết quả cũ.
    // [Luồng] Gọi từ: PracticeController.submitPractice() dòng 682
    @Transactional
    public PracticeAttempt submit(Long userId, Long attemptId, Map<String, String> submitted) { // hàm submit: gửi (trả PracticeAttempt)
        return submit(userId, attemptId, submitted, 0); // trả submit(userId, attemptId, submitted, 0) → PracticeService.submit() dòng 409
    }

    // ===== NỘP BÀI (KHÔNG PHẢI LỘ TRÌNH) =====
    // [Luồng] Gọi từ: PracticeService.submit() dòng 404
    public PracticeAttempt submit(Long userId, Long attemptId, Map<String, String> submitted, int elapsedSeconds) {
        return submit(userId, attemptId, submitted, elapsedSeconds, false); // trả submit(userId, attemptId, submitted, elapsedSecon… → PracticeService.submit() dòng 416
    }

    // ===== NỘP BÀI VÀ CHẤM =====
    // Gọi từ PracticeController.submit() / RoadmapController (isRoadmap = true -> thưởng Xu Lộ trình)
    @Transactional
    public PracticeAttempt submit(Long userId, Long attemptId, Map<String, String> submitted, int elapsedSeconds, boolean isRoadmap) { // hàm submit: gửi (trả PracticeAttempt)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        // Khóa lượt của user
        PracticeAttempt attempt = attempts.findOwnedForUpdate(attemptId, userId) // → PracticeAttemptRepository.findOwnedForUpdate() dòng 27
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lượt luyện tập.")); // không có thì báo lỗi
        // Đã nộp -> trả kết quả cũ
        if (attempt.getCompletedAt() != null) return attempt;

        // Đọc các câu của lượt
        List<Long> ids = parseIds(attempt.getQuestionIds()); // → PracticeService.parseIds() dòng 660
        List<Question> questions = this.questions.findAllById(ids); // questions = kết quả questions.findAllById()
        Map<Long, Question> byId = questions.stream().collect(Collectors.toMap(Question::getId, q -> q)); // byId = kết quả questions.stream()
        Map<String, Integer> answers = new LinkedHashMap<>(); // answers = tạo mới LinkedHashMap<>
        Map<String, String> checked = com.hottopik.service.exam.CheckedAnswers.read(attempt.getCheckedAnswersJson()); // checked = kết quả attempt.getCheckedAnswersJson()
        // Số câu đúng
        int score = 0;
        for (Long id : ids) { // duyệt từng id trong ids
            // Đáp án: đã khóa > gửi lên
            String raw = checked.getOrDefault(String.valueOf(id), submitted.get(String.valueOf(id)));
            if (raw == null) raw = submitted.get("answer_" + id); // nếu raw chưa có
            Integer selected = null; // selected = null
            try { if (raw != null) selected = Integer.parseInt(raw); } catch (NumberFormatException ignored) { } // tiếp câu lệnh của dòng trên
            if (selected != null && (selected < 1 || selected > 4)) selected = null; // nếu selected có giá trị và (selected < 1 hoặc selected > 4)
            if (selected != null) answers.put(id.toString(), selected); // nếu selected có giá trị
            // So với đáp án đúng trong ngân hàng
            Question q = byId.get(id);
            if (q != null && selected != null && q.getAnswerIndex() == selected) score++; // nếu q có giá trị và selected có giá trị và q.getAnswerIndex() == selected
        }
        // Lưu kết quả và khóa lượt
        attempt.setAnswersJson(writeJson(answers)); // → PracticeService.writeJson() dòng 666
        attempt.setScore(score); // gọi attempt.setScore()
        attempt.setCompletedAt(LocalDateTime.now()); // gọi attempt.setCompletedAt()
        if (elapsedSeconds > 0) { // nếu elapsedSeconds > 0
            attempt.setElapsedSeconds(elapsedSeconds); // gọi attempt.setElapsedSeconds()
        }
        PracticeAttempt saved = attempts.saveAndFlush(attempt); // saved = kết quả attempts.saveAndFlush()
        // Thưởng Xu: luyện tập (CoinService.earnPracticeReward) và bài đầu tiên trong ngày nếu làm ≥ 50%
        if (coinService != null && !ids.isEmpty()) {
            coinService.earnPracticeReward(userId, saved.getId(), isRoadmap, answers.size(), ids.size()); // gọi coinService.earnPracticeReward() → CoinService.earnPracticeReward() dòng 161
            if (answers.size() * 2 >= ids.size()) { // nếu answers.size() * 2 >= ids.size()
                coinService.earnDailyActiveReward(userId); // gọi coinService.earnDailyActiveReward() → CoinService.earnDailyActiveReward() dòng 151
            }
        }
        return saved; // trả saved
    }

    // ===== CÁC CÂU CỦA LƯỢT (ĐÚNG THỨ TỰ) =====
    // [Luồng] Gọi từ: PracticeController.playPractice() dòng 428
    @Transactional(readOnly = true)
    public List<QuestionView> questions(PracticeAttempt attempt) { // hàm questions: câu hỏi (trả List<QuestionView>)
        // Đọc câu kèm media
        Map<Long, Question> byId = this.questions.findWithMediaByIdIn(parseIds(attempt.getQuestionIds())).stream() // → QuestionRepository.findWithMediaByIdIn() dòng 101 → PracticeService.parseIds() dòng 660
                .collect(Collectors.toMap(Question::getId, q -> q)); // gom kết quả
        // Sắp theo thứ tự id trong lượt
        List<Question> ordered = parseIds(attempt.getQuestionIds()).stream().map(byId::get).filter(Objects::nonNull).toList(); // → PracticeService.parseIds() dòng 660
        List<QuestionView> views = new ArrayList<>(); // views = tạo mới ArrayList<>
        for (int i = 0; i < ordered.size(); i++) { // vòng lặp theo chỉ số
            views.add(view(ordered.get(i), i + 1)); // gọi views.add() → PracticeService.view() dòng 624
        }
        return views; // trả views
    }

    // ===== KIỂM TRA ĐÁP ÁN & KHÓA LỰA CHỌN TỨC THÌ =====
    // Gọi từ PracticeController.check() (nút "Kiểm tra" từng câu)
    // - Khóa lượt (findOwnedForUpdate) để chặn gửi đồng thời từ nhiều tab.
    // - Lựa chọn phải 1..4, câu thuộc lượt, bài chưa nộp.
    // - Khóa vĩnh viễn lựa chọn lần đầu (putIfAbsent) trong checked_answers_json.
    // - Trả QuestionFeedback(đáp án đúng, đúng/sai, giải thích, script (bài Nghe), audio, lựa chọn đã khóa).
    @Transactional
    public com.hottopik.dto.QuestionFeedback check(Long userId, Long attemptId, Long questionId, int selected) { // hàm check: kiểm tra (trả com.hottopik.dto.QuestionFeed…)
        // Chưa đăng nhập -> HTTP 401
        if (userId == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED);
        // Lượt không thuộc user -> HTTP 404
        PracticeAttempt attempt = attempts.findOwnedForUpdate(attemptId, userId) // → PracticeAttemptRepository.findOwnedForUpdate() dòng 27
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND)); // không có thì báo lỗi
        // Lựa chọn sai / câu không thuộc lượt -> HTTP 400
        if (selected < 1 || selected > 4 || !parseIds(attempt.getQuestionIds()).contains(questionId)) { // → PracticeService.parseIds() dòng 660
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST); // báo lỗi
        }
        if (attempt.getCompletedAt() != null) throw new IllegalArgumentException("Bài đã nộp."); // nếu attempt.getCompletedAt() có giá trị -> báo lỗi
        // Khóa lựa chọn lần đầu; lần sau dùng lại lựa chọn đã khóa
        Map<String,String> locked = com.hottopik.service.exam.CheckedAnswers.read(attempt.getCheckedAnswersJson());
        locked.putIfAbsent(questionId.toString(), String.valueOf(selected)); // gọi locked.putIfAbsent()
        selected = Integer.parseInt(locked.get(questionId.toString())); // cập nhật selected
        attempt.setCheckedAnswersJson(com.hottopik.service.exam.CheckedAnswers.write(locked)); // gọi attempt.setCheckedAnswersJson()
        attempts.save(attempt); // gọi attempts.save()
        // Phản hồi
        Question q = questions.findById(questionId).orElseThrow();
        return new com.hottopik.dto.QuestionFeedback(q.getAnswerIndex(), q.getAnswerIndex() == selected, // trả kết quả của q.getAnswerIndex()
                q.getExplanationVi(), attempt.getSkill() == Skill.LISTENING && q.getGroup() != null ? q.getGroup().getScriptKo() : null, null, selected); // gọi q.getExplanationVi()
    }

    // ===== KẾT QUẢ 1 LƯỢT =====
    // Ghép đáp án đã lưu với câu trong ngân hàng theo ID để tạo AnswerView(selected, correct).
    // Nội dung/giải thích được đọc từ ngân hàng hiện tại; đây chưa phải bản chụp nội dung bất biến tại thời điểm thi.
    // Tính thời lượng từ mốc server và lấy lịch sử đã nộp cùng userId + typeCode để template hiển thị.
    // [Luồng] Gọi từ: PracticeController.playPractice() dòng 421, PracticeController.practiceResult() dòng 738
    @Transactional(readOnly = true)
    public ResultView result(Long userId, Long attemptId) { // hàm result: kết quả (trả ResultView)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        // Lượt phải thuộc user
        PracticeAttempt attempt = attempts.findByIdAndUserId(attemptId, userId) // → PracticeAttemptRepository.findByIdAndUserId() dòng 29
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kết quả.")); // không có thì báo lỗi
        // Đáp án đã chọn
        Map<String, Integer> selected = readAnswers(attempt.getAnswersJson()); // → PracticeService.readAnswers() dòng 671
        // Các câu theo thứ tự
        Map<Long, Question> byId = questions.findWithMediaByIdIn(parseIds(attempt.getQuestionIds())).stream() // → QuestionRepository.findWithMediaByIdIn() dòng 101 → PracticeService.parseIds() dòng 660
                .collect(Collectors.toMap(Question::getId, q -> q)); // gom kết quả
        List<Question> ordered = parseIds(attempt.getQuestionIds()).stream().map(byId::get).filter(Objects::nonNull).toList(); // ordered = kết quả attempt.getQuestionIds() → PracticeService.parseIds() dòng 660
        List<AnswerView> answerViews = new ArrayList<>(); // answerViews = tạo mới ArrayList<>
        for (int i = 0; i < ordered.size(); i++) { // vòng lặp theo chỉ số
            Question q = ordered.get(i); // q = kết quả ordered.get()
            int no = i + 1; // no = i + 1
            Integer sel = selected.get(q.getId().toString()); // sel = kết quả selected.get()
            // Đúng nếu chọn đúng đáp án, hoặc câu được cộng điểm sau khi sửa (credited)
            boolean correct = sel != null
                    && (sel == q.getAnswerIndex() || com.hottopik.service.exam.CheckedAnswers.read(attempt.getCreditedAnswersJson()).containsKey(q.getId().toString())); // tiếp biểu thức của dòng trên
            answerViews.add(new AnswerView(view(q, no), sel, correct)); // gọi answerViews.add() → PracticeService.view() dòng 624
        }
        // Thời gian làm: elapsedSeconds, nếu không có thì completedAt - startedAt
        long dur = attempt.getElapsedSeconds() != null && attempt.getElapsedSeconds() > 0 ? attempt.getElapsedSeconds()
                : (attempt.getStartedAt() == null || attempt.getCompletedAt() == null ? 0 // tiếp biểu thức của dòng trên
                : Duration.between(attempt.getStartedAt(), attempt.getCompletedAt()).toSeconds()); // tiếp biểu thức của dòng trên
        String duration = formatDuration(dur); // duration = formatDuration(dur) → PracticeService.formatDuration() dòng 676
        return new ResultView(attempt, type(attempt.getTypeCode()), answerViews, // trả kết quả của attempt.getTypeCode() → PracticeService.type() dòng 651
                duration, attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId, attempt.getTypeCode())); // gọi attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() dòng 17
    }

    // ===== TÌM LƯỢT CỦA USER =====
    // [Luồng] Gọi từ: PracticeController.pausePractice() dòng 632
    @Transactional(readOnly = true)
    public Optional<PracticeAttempt> findAttempt(Long userId, Long attemptId) { // hàm findAttempt: tìm lượt làm (trả Optional<PracticeAttempt>)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        return attempts.findByIdAndUserId(attemptId, userId); // trả kết quả của attempts.findByIdAndUserId() → PracticeAttemptRepository.findByIdAndUserId() dòng 29
    }

    // ===== LƯỢT ĐANG LÀM DỞ CỦA DẠNG =====
    // Trả lượt dở đầu tiên có hoạt động; lượt dở trống (chưa làm gì) bị xóa
    // [Luồng] Gọi từ: PracticeController.preparePractice() dòng 218
    @Transactional
    public Optional<PracticeAttempt> findPendingAttempt(Long userId, String typeCode) { // hàm findPendingAttempt: tìm đang chờ lượt làm (trả Optional<PracticeAttempt>)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        List<PracticeAttempt> pendings = attempts.findByUserIdAndTypeCodeAndCompletedAtIsNullOrderByIdDesc(userId, typeCode); // pendings = kết quả attempts.findByUserIdAndTypeCodeAndCompletedAtIsNullOrderByIdDesc() → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNullOrderByIdDesc() dòng 19
        for (PracticeAttempt p : pendings) { // duyệt từng p trong pendings
            if (hasActivity(p)) { // nếu hasActivity(p) → PracticeService.hasActivity() dòng 604
                return Optional.of(p); // trả Optional.of(p)
            } else { // trường hợp còn lại
                attempts.delete(p); // gọi attempts.delete()
            }
        }
        return Optional.empty(); // trả Optional.empty()
    }

    // ===== MỌI LƯỢT CỦA DẠNG (ĐÃ NỘP + ĐANG DỞ CÓ HOẠT ĐỘNG) =====
    // Lượt trống bị xóa khỏi DB
    // [Luồng] Gọi từ: PracticeController.preparePractice() dòng 220
    @Transactional
    public List<PracticeAttempt> allHistoryOfType(Long userId, String typeCode) { // hàm allHistoryOfType: tất cả lịch sử của dạng (trả List<PracticeAttempt>)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        List<PracticeAttempt> list = attempts.findByUserIdAndTypeCodeOrderByStartedAtDescIdDesc(userId, typeCode); // list = kết quả attempts.findByUserIdAndTypeCodeOrderByStartedAtDescIdDesc() → PracticeAttemptRepository.findByUserIdAndTypeCodeOrderByStartedAtDescIdDesc() dòng 21
        List<PracticeAttempt> result = new ArrayList<>(); // result = tạo mới ArrayList<>
        for (PracticeAttempt a : list) { // duyệt từng a trong list
            if (a.getCompletedAt() != null || hasActivity(a)) { // nếu a.getCompletedAt() có giá trị hoặc hasActivity(a) → PracticeService.hasActivity() dòng 604
                result.add(a); // gọi result.add()
            } else { // trường hợp còn lại
                attempts.delete(a); // gọi attempts.delete()
            }
        }
        return result; // trả result
    }

    // ===== CÁC LƯỢT ĐÃ NỘP CỦA DẠNG =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<PracticeAttempt> historyOfType(Long userId, String typeCode) { // hàm historyOfType: lịch sử của dạng (trả List<PracticeAttempt>)
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để luyện tập."); // khách không có lượt luyện tập (không ghi vào tài khoản khác)
        return attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc(userId, typeCode); // trả kết quả của attempts.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() → PracticeAttemptRepository.findByUserIdAndTypeCodeAndCompletedAtIsNotNullOrderByCompletedAtDesc() dòng 17
    }

    // Đọc JSON danh sách cờ "Chưa chắc" (lỗi -> rỗng)
    // [Luồng] Gọi từ: PracticeService.hasActivity() dòng 607
    public static List<String> readFlags(String raw) {
        if (raw == null || raw.isBlank()) return List.of(); // nếu raw chưa có hoặc raw trống -> dừng, trả kết quả
        try { return JSON.readValue(raw, new TypeReference<>() {}); } catch (Exception e) { return List.of(); } // tiếp câu lệnh của dòng trên
    }

    // Lượt có hoạt động không (đã chọn đáp án hoặc gắn cờ)
    // [Luồng] Gọi từ: PracticeService.start() dòng 194, PracticeService.findPendingAttempt() dòng 560, PracticeService.allHistoryOfType() dòng 578
    public boolean hasActivity(PracticeAttempt attempt) {
        if (attempt == null) return false; // nếu attempt chưa có -> dừng, trả kết quả
        Map<String, Integer> ans = readAnswers(attempt.getAnswersJson()); // ans = kết quả attempt.getAnswersJson() → PracticeService.readAnswers() dòng 671
        List<String> flg = readFlags(attempt.getFlagsJson()); // flg = kết quả attempt.getFlagsJson() → PracticeService.readFlags() dòng 597
        return !ans.isEmpty() || !flg.isEmpty(); // trả kết quả của ans.isEmpty()
    }

    // Hàm phụ: kho câu của dạng
    // Lấy câu theo vị trí chuẩn vì khuôn nhập thủ công có thể dùng ở nhiều số câu.
    // Lọc theo track + skill + số câu chuẩn; không chỉ dựa typeCode nhập tay vì khuôn nhập có thể dùng ở nhiều vị trí.
    // [Luồng] Gọi từ: PracticeService.summaries() dòng 92, PracticeService.allSummaries() dòng 146, PracticeService.start() dòng 179
    private List<Question> pool(QuestionTypeDef type) {
        List<Question> list = questions.findPracticeCandidates(type.track(), type.skill(), type.numbers()); // list = kết quả questions.findPracticeCandidates() → QuestionRepository.findPracticeCandidates() dòng 43 → QuestionTypeDef.numbers() dòng 52
        return list.stream() // trả kết quả của list.stream()
                .sorted(Comparator.comparingInt(Question::getOriginalNo)) // sắp xếp
                .toList(); // ra danh sách
    }

    // Hàm phụ: câu -> QuestionView; media dùng link /practice/media/{id nguồn đề}/{tên đã mã hóa}
    // [Luồng] Gọi từ: PracticeService.questions() dòng 473, PracticeService.result() dòng 533, PracticeService.view() dòng 646
    private QuestionView view(Question q, int no) {
        QuestionGroup g = q.getGroup(); // g = kết quả q.getGroup()
        String audio = g != null ? g.getAudioFile() : null; // audio = kết quả g.getAudioFile()
        String image = g != null ? g.getImageFile() : null; // image = kết quả g.getImageFile()
        // Nguồn đề (của nhóm, hoặc của câu)
        ExamSource source = (g != null && g.getSource() != null) ? g.getSource() : q.getSource();
        Long sourceId = source != null ? source.getId() : null; // sourceId = kết quả source.getId()
        String mediaBase = sourceId != null ? "/practice/media/" + sourceId + "/" : null; // mediaBase = sourceId != null ? "/practice/media/" + sourceId …
        String audioUrl = (audio != null && !audio.isBlank() && mediaBase != null) // audioUrl = kết quả audio.isBlank()
                ? mediaBase + org.springframework.web.util.UriUtils.encodePathSegment(audio, java.nio.charset.StandardCharsets.UTF_8) // tiếp biểu thức của dòng trên
                : null; // tiếp biểu thức của dòng trên
        String imageUrl = (image != null && !image.isBlank() && mediaBase != null) // imageUrl = kết quả image.isBlank()
                ? mediaBase + org.springframework.web.util.UriUtils.encodePathSegment(image, java.nio.charset.StandardCharsets.UTF_8) // tiếp biểu thức của dòng trên
                : null; // tiếp biểu thức của dòng trên
        return new QuestionView(q.getId(), no, q.getPromptKo(), q.options(), q.getAnswerIndex(), // trả kết quả của q.getId() → Question.options() dòng 126
                q.getExplanationVi(), g != null ? g.getPassageKo() : null, g != null ? g.getScriptKo() : null, // gọi q.getExplanationVi()
                audioUrl, imageUrl, mediaBase, q.getOriginalNo()); // gọi q.getOriginalNo()
    }

    // Hàm phụ: QuestionView với số thứ tự = số câu gốc
    // [Luồng] Gọi từ: PracticeService.questions() dòng 473, PracticeService.result() dòng 533
    private QuestionView view(Question q) {
        return view(q, q.getOriginalNo()); // trả kết quả của q.getOriginalNo() → PracticeService.view() dòng 624
    }

    // Hàm phụ: mã dạng -> QuestionTypeDef (không có -> lỗi)
    // [Luồng] Gọi từ: PracticeService.start() dòng 176, PracticeService.result() dòng 540
    private QuestionTypeDef type(String code) {
        return QuestionTypeCatalog.byCode(code).orElseThrow(() -> new IllegalArgumentException("Dạng câu không hợp lệ: " + code)); // trả QuestionTypeCatalog.byCode(code).orElseThrow(() -… → QuestionTypeCatalog.byCode() dòng 180
    }

    // Hàm phụ: phần trăm làm tròn
    // [Luồng] Gọi từ: PracticeService.summaries() dòng 97, 98, PracticeService.allSummaries() dòng 137, 149, 150
    private static int percent(int score, int total) { return total == 0 ? 0 : Math.round(score * 100f / total); }
    // Hàm phụ: "1,2,3" -> [1, 2, 3]
    // [Luồng] Gọi từ: PracticeService.start() dòng 195, 207, PracticeService.save() dòng 359, PracticeService.submit() dòng 425, PracticeService.questions() dòng 467, 470, PracticeService.check() dòng 492, PracticeService.result() dòng 522, 524
    private static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) return List.of(); // nếu raw chưa có hoặc raw trống -> dừng, trả kết quả
        return Arrays.stream(raw.split(",")).map(Long::parseLong).toList(); // trả kết quả của raw.split()
    }
    // Hàm phụ: đối tượng -> JSON
    // [Luồng] Gọi từ: PracticeService.save() dòng 389, 390, PracticeService.submit() dòng 445
    private static String writeJson(Object value) {
        try { return JSON.writeValueAsString(value); } catch (Exception e) { return "{}"; } // đổi đối tượng sang chuỗi JSON; lỗi thì trả "{}"
    }
    // Đọc JSON đáp án {"id": số} (lỗi -> rỗng)
    // [Luồng] Gọi từ: PracticeService.result() dòng 520, PracticeService.hasActivity() dòng 606, PracticeController.playPractice() dòng 437
    public static Map<String, Integer> readAnswers(String raw) {
        try { return JSON.readValue(raw, new TypeReference<>() {}); } catch (Exception e) { return Map.of(); } // đọc chuỗi JSON thành Map; lỗi thì trả Map rỗng
    }
    // Hàm phụ: số giây -> "mm:ss"
    // [Luồng] Gọi từ: PracticeService.result() dòng 539
    private static String formatDuration(long seconds) {
        long elapsed = Math.max(0, seconds); // elapsed = Math.max(0, seconds)
        return String.format(Locale.ROOT, "%02d:%02d", elapsed / 60, elapsed % 60); // trả String.format(Locale.ROOT, "%02d:%02d", elapsed /…
    }
}
