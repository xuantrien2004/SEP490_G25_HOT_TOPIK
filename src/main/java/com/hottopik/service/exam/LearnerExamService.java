package com.hottopik.service.exam; // gói service đề thi

import com.fasterxml.jackson.core.type.TypeReference; // kiểu generic để Jackson đọc Map<String,String>
import com.fasterxml.jackson.databind.ObjectMapper; // Jackson: đọc/ghi answersJson
import com.hottopik.entity.exam.*; // entity đề: Exam, ExamAttempt, ExamItem, Question, WritingPrompt, Skill, Track...
import com.hottopik.repository.exam.ExamAttemptRepository; // repo lượt làm bài
import com.hottopik.repository.exam.ExamRepository; // repo đề thi
import org.springframework.http.HttpStatus; // mã HTTP (403, 404, 401...)
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB
import org.springframework.web.server.ResponseStatusException; // exception trả mã HTTP cho trình duyệt

import java.time.Duration; // tính số giây đã trôi
import java.time.LocalDateTime; // mốc thời gian bắt đầu / nộp
import java.util.*; // List, Map, Set, Optional, Comparator, Locale...
import java.util.stream.Collectors; // gom stream

// ===== LearnerExamService: HỌC VIÊN LÀM ĐỀ THI =====
// Thư viện đề, bắt đầu / làm tiếp / lưu / nộp / xem kết quả, gửi bài Viết cho giáo viên.
// Gọi từ LearnerExamController (/exam, /lam-bai, /ket-qua), LearnerController (trang chủ), ProgressService (tiến độ)
@Service // Spring bean
@Transactional // mọi hàm public chạy trong transaction
public class LearnerExamService { // khai báo class
    // ===== RECORD Card: 1 THẺ ĐỀ TRONG THƯ VIỆN =====
    public record Card(Long id, String title, String badge, String badgeColor, String badgeTextColor, // id đề, tên, nhãn trạng thái, màu nền / chữ của nhãn
                       String sub, String history, boolean isDone, boolean inProgress, // dòng phụ, lịch sử, đã làm, đang làm dở
                       String btnOutline, String btnPrimary, String outlineUrl, String primaryUrl, // chữ 2 nút, link 2 nút
                       boolean primaryPost, boolean isVipOnly, boolean isFreeExam) {} // nút chính là POST, chỉ VIP, đề miễn phí / đã mở xu
    // Answers/explanations are included only in the result DTO, never in the play model.
    // ===== RECORD Choice: 1 PHƯƠNG ÁN (chữ hoặc ảnh) =====
    public record Choice(String text, String image) {} // text = nội dung, image = link ảnh nếu phương án là file ảnh; dùng cả ở dto/QuestionPlayerItem
    // ===== RECORD QuestionView: 1 CÂU TRẮC NGHIỆM TRÊN TRANG LÀM BÀI / KẾT QUẢ =====
    public record QuestionView(Long questionId, int no, String key, Skill skill, String label, String instruction, String prompt, String passage, // id câu, số câu, key "q<ExamItem.id>", kỹ năng, nhãn, hướng dẫn, đề, đoạn văn
                               String audio, String image, List<Choice> options, String selected, // link file nghe, ảnh, phương án, lựa chọn đã lưu
                               Integer answer, String explanation, String script) { // đáp án, giải thích, lời thoại (chỉ có khi xem kết quả)
        public Long id() { return questionId; } // alias id() cho template
    }
    // ===== RECORD WritingView: 1 CÂU VIẾT =====
    public record WritingView(Long promptId, String key, int no, String prompt, String image, List<Map<String, Object>> chart, // id đề Viết, key "w<id>", số câu, đề, ảnh, dữ liệu biểu đồ
                              String selected, String modelAnswer, String rubric, String keys1, String keys2) { // bài đã viết, bài mẫu, tiêu chí chấm, đáp án ㉠/㉡
        public WritingView(Long promptId, String key, int no, String prompt, String image, List<Map<String, Object>> chart, // constructor phụ không có keys1/keys2
                           String selected, String modelAnswer, String rubric) { // bài viết, bài mẫu, tiêu chí
            this(promptId, key, no, prompt, image, chart, selected, modelAnswer, rubric, null, null); // gọi constructor chính với keys = null
        }
        public Long id() { return promptId; } // alias id() cho template
    }
    // ===== RECORD Paper: TOÀN BỘ DỮ LIỆU 1 TRANG LÀM BÀI / KẾT QUẢ =====
    public record Paper(ExamAttempt attempt, String title, Track track, ExamKind kind, // lượt làm, tên đề, cấp thi, loại đề
                        int remainingSeconds, List<QuestionView> questions, List<WritingView> writing, // số giây còn lại, câu trắc nghiệm, câu Viết
                        List<ExamAttempt> history) {} // lịch sử các lượt đã nộp
    // ===== RECORD SaveResult: KẾT QUẢ LƯU / NỘP (trả JSON) =====
    public record SaveResult(int remainingSeconds, boolean completed, String backUrl, boolean noProgress) { // giây còn lại, đã hoàn tất, link quay về, lượt rỗng đã bị xoá
        public SaveResult(int remainingSeconds, boolean completed, String backUrl) { // constructor phụ
            this(remainingSeconds, completed, backUrl, false); // noProgress mặc định false
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper(); // Jackson đọc/ghi answersJson
    private final ExamRepository exams; // repo đề
    private final ExamAttemptRepository attempts; // repo lượt làm
    private final com.hottopik.service.WritingSubmissionService writingSubmissions; // service bài Viết gửi giáo viên / AI chấm
    private final com.hottopik.service.UserService userService; // service user (lấy UserDTO khi AI chấm)

    @org.springframework.beans.factory.annotation.Autowired(required = false) // inject tuỳ chọn (có thể không có bean)
    private com.hottopik.repository.UserUnlockedExamRepository unlockedExamRepository; // repo đề đã mở khoá bằng xu

    @org.springframework.beans.factory.annotation.Autowired(required = false) // inject tuỳ chọn
    private com.hottopik.service.CoinService coinService; // service xu (thưởng xu khi nộp bài)

    @org.springframework.beans.factory.annotation.Autowired // Spring dùng constructor này
    // ===== CONSTRUCTOR =====
    public LearnerExamService(ExamRepository exams, ExamAttemptRepository attempts, // nhận repo đề, repo lượt làm
                              com.hottopik.service.WritingSubmissionService writingSubmissions, // service bài Viết
                              @org.springframework.beans.factory.annotation.Autowired(required = false) com.hottopik.service.UserService userService) { // service user (tuỳ chọn)
        this.exams = exams; // gán repo đề
        this.attempts = attempts; // gán repo lượt làm
        this.writingSubmissions = writingSubmissions; // gán service bài Viết
        this.userService = userService; // gán service user
    }

    // constructor phụ (dùng trong test), không có UserService
    public LearnerExamService(ExamRepository exams, ExamAttemptRepository attempts,
                              com.hottopik.service.WritingSubmissionService writingSubmissions) { // writingSubmissions = bài viết Submissions
        this(exams, attempts, writingSubmissions, null); // gọi constructor chính với userService = null
    }

    // ===== ĐỀ FULL MOCK MIỄN PHÍ CỦA 1 CẤP THI =====
    // Gọi từ library() và start(): đề Full Mock phát hành đầu tiên dùng được là đề miễn phí
    @Transactional(readOnly = true) // chỉ đọc
    public Long getFreeMockExamId(Track track) { // track = cấp thi
        for (Exam listed : exams.findAllForLibrary()) { // duyệt đề trong thư viện
            if (!published(listed)) continue; // chưa phát hành thì bỏ
            Exam exam = exams.findForComposerById(listed.getId()).orElse(null); // nạp đầy đủ câu của đề
            if (exam != null && usable(exam) && exam.getKind() == ExamKind.FULL && exam.getTrack() == track) { // dùng được, là Full Mock, đúng cấp thi
                return exam.getId(); // trả id đề miễn phí
            }
        }
        return null; // không có đề nào
    }

    // ===== THƯ VIỆN ĐỀ (BẢN KHÔNG VIP) =====
    // Gọi từ LearnerController / LearnerExamController
    public Map<String, Map<String, List<Card>>> library(Long userId) {
        return library(userId, false); // gọi library(userId, false)
    }

    // ===== THƯ VIỆN ĐỀ CHO HỌC VIÊN =====
    // Gọi từ LearnerExamController (/exam) và LearnerController (trang chủ)
    // Tạo sẵn các ngăn I/II và full/listening/reading/writing để frontend vẫn render được khi ngăn rỗng.
    // Chỉ giữ đề đã phát hành (hoặc đang chờ duyệt lưu trữ) và còn dữ liệu dùng được.
    // Nhóm lịch sử theo exam.id: full mock và mini có ID khác nhau nên không chia sẻ trạng thái đang làm/đã làm.
    // Ưu tiên lượt còn tiếp tục được, sau đó kết quả đã nộp; Card chứa luôn nhãn/nút/URL cho giao diện.
    public Map<String, Map<String, List<Card>>> library(Long userId, boolean isVip) { // userId từ session, isVip = user có gói VIP
        Map<String, Map<String, List<Card>>> data = new LinkedHashMap<>(); // kết quả: cấp thi -> loại đề -> danh sách thẻ
        for (String track : List.of("I", "II")) { // 2 cấp I và II
            Map<String, List<Card>> kinds = new LinkedHashMap<>(); // các ngăn loại đề
            for (String kind : List.of("full", "listening", "reading", "writing")) kinds.put(kind, new ArrayList<>()); // tạo sẵn 4 ngăn rỗng
            data.put(track, kinds); // gắn vào cấp thi
        }

        Long freeMockIId = getFreeMockExamId(Track.TOPIK_I); // đề miễn phí TOPIK I qua getFreeMockExamId()
        Long freeMockIIId = getFreeMockExamId(Track.TOPIK_II); // đề miễn phí TOPIK II
        Set<Long> unlockedIds = (userId != null && !isVip && unlockedExamRepository != null) // user thường đã đăng nhập: lấy các đề đã mở khoá bằng xu
                ? unlockedExamRepository.findExamIdsByUserId(userId) // SELECT examId theo userId
                : Set.of(); // VIP / khách: tập rỗng

        Map<Long, List<ExamAttempt>> history = userId == null ? Map.of() // lịch sử lượt làm của user, gom theo id đề
                : attempts.findByUserIdOrderByStartedAtDescIdDesc(userId).stream() // SELECT lượt làm mới nhất trước
                .collect(Collectors.groupingBy(a -> a.getExam().getId())); // gom theo exam.id
        for (Exam listed : exams.findAllForLibrary()) { // duyệt đề trong thư viện
            if (!published(listed)) continue; // chưa phát hành thì bỏ
            Exam exam = exams.findForComposerById(listed.getId()).orElseThrow(); // nạp đầy đủ câu của đề
            if (!usable(exam)) continue; // đề không dùng được thì bỏ
            List<ExamAttempt> mine = history.getOrDefault(exam.getId(), List.of()); // lượt làm của user với đề này
            ExamAttempt pending = mine.stream().filter(this::resumable).findFirst().orElse(null); // lượt đang làm dở còn tiếp tục được (resumable)
            ExamAttempt done = mine.stream().filter(a -> a.getCompletedAt() != null).findFirst().orElse(null); // lượt đã nộp gần nhất
            String state = pending != null ? "Đang làm dở" : done != null ? "Đã làm" : "Chưa làm"; // nhãn trạng thái
            long completed = mine.stream().filter(a -> a.getCompletedAt() != null).count(); // số lần đã nộp
            String recent = done == null ? "Chưa nộp bài" : "Lần gần nhất: " // dòng lịch sử
                    + (done.getTotal() == 0 ? "Đã lưu bài Viết" : done.getCorrect() + "/" + done.getTotal() + " câu trắc nghiệm đúng") // kết quả lần gần nhất
                    + " · đã làm " + completed + " lần"; // số lần đã làm
            if (pending != null) recent = "Đã lưu " + read(pending).size() + " câu trả lời · " + recent; // đang làm dở thì thêm số câu đã lưu (read())

            boolean isFreeExam = (exam.getId().equals(freeMockIId) || exam.getId().equals(freeMockIIId)); // là đề miễn phí
            boolean isCoinUnlocked = unlockedIds.contains(exam.getId()); // đã mở khoá bằng xu
            boolean hasAccess = isVip || isFreeExam || isCoinUnlocked; // được làm khi VIP / miễn phí / đã mở xu
            boolean isVipOnly = !hasAccess; // không được làm -> thẻ chỉ VIP

            String badge = state; // nhãn mặc định = trạng thái
            String badgeColor = pending != null ? "#FEF3C7" : done != null ? "#E6F4EA" : "#ECEAE4"; // màu nền nhãn
            String badgeTextColor = pending != null ? "#B45309" : done != null ? "#137333" : "#5F6368"; // màu chữ nhãn

            if (!hasAccess) { // không có quyền
                badge = "VIP 🔒"; // nhãn khoá VIP
                badgeColor = "#FEF3C7"; // màu nền
                badgeTextColor = "#B45309"; // màu chữ
            } else if (isCoinUnlocked && pending == null && done == null) { // đã mở xu và chưa làm
                badge = "ĐÃ MỞ XU"; // nhãn đã mở xu
                badgeColor = "#FEF3C7"; // màu nền
                badgeTextColor = "#B45309"; // màu chữ
            } else if (isFreeExam && pending == null && done == null) { // đề miễn phí và chưa làm
                badge = "MIỄN PHÍ"; // nhãn miễn phí
                badgeColor = "#E3F2EA"; // màu nền
                badgeTextColor = "#1F6B56"; // màu chữ
            }

            String btnOutline = pending != null && done != null ? "Xem kết quả" : done != null ? "Làm lại" : null; // chữ nút viền
            String btnPrimary = pending != null ? "Làm tiếp" : done != null ? "Xem kết quả" : (!hasAccess ? "Mở khóa VIP 👑" : "Bắt đầu"); // chữ nút chính
            String outlineUrl = pending != null && done != null ? "/ket-qua/" + done.getId() : "/exam/" + exam.getId() + "/retry"; // link nút viền: xem kết quả hoặc làm lại (/exam/{id}/retry)
            String primaryUrl = pending != null ? "/lam-bai/" + pending.getId() // link nút chính: làm tiếp /lam-bai/{attemptId}
                    : done != null ? "/ket-qua/" + done.getId() // hoặc xem kết quả /ket-qua/{attemptId}
                    : (!hasAccess ? "/vip/pricing" : "/exam/" + exam.getId() + "/start"); // hoặc trang mua VIP / bắt đầu /exam/{id}/start
            boolean primaryPost = pending == null && done == null && hasAccess; // nút "Bắt đầu" gửi bằng POST

            Card card = new Card(exam.getId(), exam.getName(), badge, // tạo thẻ
                    badgeColor, badgeTextColor, // màu nhãn
                    sectionLabels(exam) + " · " + exam.questionCount() + " câu · " + minutes(exam) + " phút", // dòng phụ: các phần thi · số câu · số phút
                    recent, done != null && pending == null, pending != null, // lịch sử, cờ đã làm, cờ đang làm
                    btnOutline, btnPrimary, outlineUrl, primaryUrl, // nút và link
                    primaryPost, isVipOnly, isFreeExam || isCoinUnlocked); // cờ POST, chỉ VIP, miễn phí / đã mở
            data.get(exam.getTrack() == Track.TOPIK_I ? "I" : "II") // bỏ thẻ vào ngăn cấp thi
                    .get(exam.getKind().name().toLowerCase(Locale.ROOT)).add(card); // và loại đề
        }
        return data; // trả cho controller -> template thư viện đề
    }

    // ===== BẮT ĐẦU LÀM ĐỀ (BẢN KHÔNG VIP) =====
    public ExamAttempt start(Long userId, Long examId, boolean retry) {
        return start(userId, examId, retry, false); // gọi start(..., isVip = false)
    }

    // ===== BẮT ĐẦU / LÀM TIẾP 1 ĐỀ =====
    // Gọi từ LearnerExamController (POST /exam/{id}/start, /retry)
    public ExamAttempt start(Long userId, Long examId, boolean retry, boolean isVip) { // retry = true thì luôn tạo lượt mới
        requireUser(userId); // bắt buộc đăng nhập (requireUser)
        exams.lockById(examId).orElseThrow(this::notFound); // khoá dòng đề (SELECT FOR UPDATE) tránh tạo lượt trùng
        Exam exam = exams.findForComposerById(examId).orElseThrow(this::notFound); // nạp đề kèm câu
        if (!published(exam) || !usable(exam)) throw new ExamDomainException("Đề này hiện chưa được phát hành hoặc chưa đủ dữ liệu để làm bài."); // chưa phát hành / chưa đủ dữ liệu -> lỗi
        
        // Kiểm tra quyền hạn đề thi Free vs VIP (hoặc đã mở khóa bằng Xu)
        if (!isVip) { // user không VIP
            Long freeExamId = getFreeMockExamId(exam.getTrack()); // id đề miễn phí của cấp thi
            boolean unlocked = unlockedExamRepository != null // đã mở khoá bằng xu chưa
                    && unlockedExamRepository.existsByUserIdAndExamId(userId, examId); // SELECT theo userId + examId
            if (!Objects.equals(exam.getId(), freeExamId) && !unlocked) { // không phải đề miễn phí và chưa mở khoá
                throw new ExamDomainException("Đề thi này yêu cầu tài khoản VIP hoặc mở khóa bằng Xu. Học viên miễn phí được làm 1 đề Full Mock TOPIK I và 1 đề Full Mock TOPIK II!"); // chặn, báo cần VIP hoặc xu
            }
        }
        if (!retry) { // không phải làm lại
            Optional<ExamAttempt> pending = attempts.findByUserIdOrderByStartedAtDescIdDesc(userId).stream() // tìm lượt đang làm dở của đề này
                    .filter(a -> a.getExam().getId().equals(examId) && resumable(a)).findFirst(); // cùng đề và còn tiếp tục được
            if (pending.isPresent()) return pending.get(); // có thì trả lượt cũ
        }
        ExamAttempt attempt = new ExamAttempt(); // tạo lượt mới
        attempt.setExam(exam); // gắn đề
        attempt.setUserId(userId); // gắn user
        attempt.setLastActiveAt(LocalDateTime.now()); // bắt đầu tính giờ
        attempt.setTotal(exam.getItems().size()); // tổng số câu trắc nghiệm
        if (exam.getKind() == ExamKind.FULL) { // Full Mock: làm lần lượt từng phần
            List<Skill> avail = availableSkills(exam); // các phần có trong đề (availableSkills)
            Skill firstSkill = avail.isEmpty() ? Skill.LISTENING : avail.get(0); // phần đầu tiên
            attempt.setCurrentSkill(firstSkill); // đặt phần hiện tại
            int listenSec = (exam.getListeningMinutes() > 0 ? exam.getListeningMinutes() : 60) * 60; // giây phần Nghe (mặc định 60 phút)
            int readSec = (exam.getReadingMinutes() > 0 ? exam.getReadingMinutes() : 70) * 60; // giây phần Đọc (mặc định 70 phút)
            int writeSec = (exam.getTrack() == Track.TOPIK_II) ? (exam.getWritingMinutes() > 0 ? exam.getWritingMinutes() : 50) * 60 : 0; // giây phần Viết (TOPIK II, mặc định 50 phút)
            attempt.setListeningSeconds(listenSec); // lưu giây Nghe
            attempt.setReadingSeconds(readSec); // lưu giây Đọc
            attempt.setWritingSeconds(writeSec); // lưu giây Viết
            int firstSec = getSkillSeconds(attempt, firstSkill, exam); // giây của phần đầu
            attempt.setRemainingSeconds(firstSec > 0 ? firstSec : minutes(exam) * 60); // đồng hồ = giây phần đầu
        } else { // Mini Test: 1 phần duy nhất
            attempt.setCurrentSkill(switch (exam.getKind()) { // phần theo loại đề
                case LISTENING -> Skill.LISTENING; // Mini Nghe
                case READING -> Skill.READING; // Mini Đọc
                case WRITING -> Skill.WRITING; // Mini Viết
                default -> Skill.READING; // mặc định Đọc
            });
            int sec = minutes(exam) * 60; // giây = tổng phút của đề
            attempt.setRemainingSeconds(sec); // đồng hồ
            if (attempt.getCurrentSkill() == Skill.LISTENING) attempt.setListeningSeconds(sec); // lưu vào cột giây của phần tương ứng
            else if (attempt.getCurrentSkill() == Skill.READING) attempt.setReadingSeconds(sec); // phần Đọc
            else if (attempt.getCurrentSkill() == Skill.WRITING) attempt.setWritingSeconds(sec); // phần Viết
        }
        return attempts.save(attempt); // INSERT ExamAttempt, controller redirect tới /lam-bai/{id}
    }

    // ===== MỞ TRANG LÀM BÀI =====
    // Gọi từ LearnerExamController (GET /lam-bai/{attemptId})
    // Khóa lượt thuộc chủ sở hữu; hết hạn/hết giờ thì hoàn tất, còn hợp lệ thì chốt thời gian và bắt đầu tính tiếp.
    public Paper play(Long userId, Long attemptId) { // attemptId = lượt làm
        ExamAttempt attempt = owned(userId, attemptId); // lấy lượt của chính user (khoá dòng) qua owned()
        if (attempt.getCompletedAt() == null) { // chưa nộp
            checkpoint(attempt); // chốt số giây còn lại (checkpoint)
            Exam ex = exam(attempt); // nạp đề
            if (ex.getKind() == ExamKind.FULL) { // Full Mock
                List<Skill> avail = availableSkills(ex); // các phần có trong đề
                if (!avail.isEmpty() && (attempt.getCurrentSkill() == null || !avail.contains(attempt.getCurrentSkill()))) { // phần hiện tại không hợp lệ
                    switchToSkill(attempt, avail.get(0)); // chuyển về phần đầu
                }
            }
            if (attempt.getRemainingSeconds() <= 0 && ex.getKind() == ExamKind.FULL) { // hết giờ phần hiện tại của Full Mock
                Skill next = nextSkill(attempt); // phần kế tiếp
                if (next != null) { // còn phần sau
                    switchToSkill(attempt, next); // chuyển sang phần sau
                } else { // trường hợp còn lại
                    finish(attempt); // hết phần -> nộp bài (finish)
                }
            } else if (!resumable(attempt)) { // hết hạn 7 ngày / hết giờ
                finish(attempt); // nộp bài
            } else { // trường hợp còn lại
                attempt.setLastActiveAt(LocalDateTime.now()); // còn hợp lệ: bắt đầu tính giờ lại
                attempts.saveAndFlush(attempt); // UPDATE lượt
            }
        }
        return paper(attempt, false); // dựng dữ liệu trang làm bài (ẩn đáp án) qua paper()
    }

    // ===== XEM KẾT QUẢ =====
    // Gọi từ LearnerExamController (/ket-qua/{attemptId}) và ProgressService
    public Paper result(Long userId, Long attemptId) {
        ExamAttempt attempt = owned(userId, attemptId); // lượt của chính user
        if (attempt.getCompletedAt() == null) throw new ExamDomainException("Bạn chưa nộp bài này."); // chưa nộp thì không xem được
        return paper(attempt, true); // dựng dữ liệu kèm đáp án / giải thích
    }

    // ===== GỬI TOÀN BỘ BÀI VIẾT CHO GIÁO VIÊN =====
    // Gọi từ LearnerExamController (nút "Gửi Giáo viên chấm")
    // Khóa lượt thi để nộp và gửi chấm nguyên tử, tránh tạo bài chấm trùng khi gửi lại request.
    public void sendWritingToTeacher(com.hottopik.dto.UserDTO user, Long attemptId, Map<String, String> answers, boolean submit) { // user = UserDTO trong session, answers = bài viết gửi lên, submit = nộp luôn
        if (!user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gửi Giáo viên chấm là quyền lợi VIP."); // chỉ VIP -> 403
        ExamAttempt attempt = owned(user.getId(), attemptId); // lấy lượt (khoá dòng)
        if (submit) save(user.getId(), attemptId, answers, false, true); // cần nộp thì lưu + nộp qua save()
        if (attempt.getCompletedAt() == null) throw new ExamDomainException("Vui lòng nộp bài trước khi gửi Giáo viên chấm."); // chưa nộp -> lỗi
        Map<String, String> saved = read(attempt); // câu trả lời đã lưu
        List<WritingPrompt> writing = exam(attempt).writingPrompts(); // các đề Viết của đề thi
        if (writing.stream().noneMatch(p -> com.hottopik.service.WritingSubmissionService.hasAnswer(p.getNo(), saved.get("w" + p.getId())))) // không câu nào có nội dung
            throw new ExamDomainException("Cần có nội dung bài viết để gửi Giáo viên chấm."); // báo lỗi
        // Chỉ gửi những câu được phép (có nội dung, chưa gửi/chấm, không bị từ chối ở lượt này).
        var thisAttempt = writingSubmissions.examSubmissions(user.getId(), attemptId); // các bài đã gửi trong lượt này
        var sentAny = writingSubmissions.sentToTeacherByPrompt(user.getId()); // các bài đã gửi ở bất kỳ lượt nào
        int sent = 0; // số câu đã gửi
        String rejected = null; // lý do từ chối (nếu có)
        for (WritingPrompt p : writing) { // duyệt từng câu Viết
            String ans = saved.get("w" + p.getId()); // bài viết của câu
            String reason = com.hottopik.service.WritingSubmissionService.examSendBlockReason( // lý do không được gửi (WritingSubmissionService.examSendBlockReason)
                    thisAttempt.get(p.getId()), sentAny.get(p.getId()), p.getNo(), ans); // dựa trên lượt này, lượt khác, nội dung
            if (reason == null) { // được gửi
                writingSubmissions.submitExam(user, p.getId(), ans, attemptId, attempt.getExam().getName()); // tạo bài chấm qua WritingSubmissionService.submitExam()
                sent++; // tăng đếm
            } else if (com.hottopik.service.WritingSubmissionService.isRejectedExamSubmission(thisAttempt.get(p.getId()))) { // bị giáo viên từ chối ở lượt này
                rejected = reason; // nhớ lý do
            }
        }
        if (sent == 0 && rejected != null) throw new ExamDomainException(rejected); // không gửi được câu nào vì bị từ chối -> báo lỗi
    }

    // ===== KẾT QUẢ CHẤM BÀI VIẾT CỦA 1 LƯỢT =====
    // Gọi từ LearnerExamController và ProgressService
    public Map<Long, com.hottopik.dto.WritingSubmissionDTO> writingReviews(Long userId, Long attemptId) {
        owned(userId, attemptId); // kiểm tra lượt thuộc user
        return writingSubmissions.examSubmissions(userId, attemptId); // lấy bài chấm theo lượt (promptId -> DTO)
    }

    // ===== TOÀN BỘ BÀI CHẤM VIẾT, GOM THEO LƯỢT =====
    // Gọi từ LearnerExamController (trang lịch sử)
    @Transactional(readOnly = true) // chỉ đọc
    public Map<Long, Map<Long, com.hottopik.dto.WritingSubmissionDTO>> allWritingReviewsByAttempt(Long userId) {
        if (userId == null) return Map.of(); // khách thì rỗng
        Map<Long, Map<Long, com.hottopik.dto.WritingSubmissionDTO>> map = new LinkedHashMap<>(); // attemptId -> (promptId -> bài chấm)
        for (var s : writingSubmissions.getSubmissionsByLearner(userId)) { // duyệt các bài viết của học viên
            if (s.getExamAttemptId() != null) { // bài thuộc 1 lượt thi
                map.computeIfAbsent(s.getExamAttemptId(), k -> new LinkedHashMap<>()).put(s.getPromptId(), s); // gom vào map
            }
        }
        return map; // trả map
    }

    // ===== BÀI VIẾT ĐÃ GỬI THEO ĐỀ VIẾT =====
    // Gọi từ LearnerExamController và ProgressService
    @Transactional(readOnly = true) // chỉ đọc
    public Map<Long, com.hottopik.dto.WritingSubmissionDTO> sentToTeacherByPrompt(Long userId) {
        return writingSubmissions.sentToTeacherByPrompt(userId); // chuyển sang WritingSubmissionService.sentToTeacherByPrompt()
    }
    // ===== GỬI 1 CÂU VIẾT CHO GIÁO VIÊN =====
    // Gọi từ LearnerExamController (nút gửi riêng 1 câu)
    public void sendSingleWritingToTeacher(com.hottopik.dto.UserDTO user, Long attemptId, Long promptId) { // promptId = đề Viết cần gửi
        if (!user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gửi Giáo viên chấm là quyền lợi VIP."); // chỉ VIP -> 403
        ExamAttempt attempt = owned(user.getId(), attemptId); // lượt của user
        if (attempt.getCompletedAt() == null) throw new ExamDomainException("Vui lòng nộp bài trước khi gửi Giáo viên chấm."); // chưa nộp -> lỗi
        Map<String, String> saved = read(attempt); // câu trả lời đã lưu
        WritingPrompt p = exam(attempt).writingPrompts().stream() // tìm đề Viết trong đề thi
                .filter(wp -> wp.getId().equals(promptId)).findFirst() // đúng promptId
                .orElseThrow(() -> new ExamDomainException("Không tìm thấy câu viết.")); // không có -> lỗi
        String ans = saved.get("w" + p.getId()); // bài viết của câu
        if (!com.hottopik.service.WritingSubmissionService.hasAnswer(p.getNo(), ans)) // chưa có nội dung
            throw new ExamDomainException("Câu này chưa có nội dung nên không thể gửi Giáo viên chấm."); // báo lỗi
        writingSubmissions.submitExam(user, p.getId(), ans, attemptId, attempt.getExam().getName()); // tạo bài chấm qua WritingSubmissionService.submitExam()
    }

    // ===== LƯU / TẠM DỪNG / NỘP BÀI =====
    // Gọi từ LearnerExamController (autosave, "Lưu và thoát", "Nộp bài") và sendWritingToTeacher()
    // Đã nộp thì không sửa nữa; lượt không còn hợp lệ được kết thúc bằng đáp án đã lưu, không nhận bài đến muộn.
    // Duyệt câu thuộc đề để whitelist key: q<ExamItem.id> nhận 1..4, w<WritingPrompt.id> nhận bài tối đa 6000 ký tự.
    // Gộp vào answersJson hiện tại; chốt giờ ở server, pause ngừng đồng hồ, submit gọi finish().
    // Không dùng questionId làm key MC vì cùng câu ngân hàng có thể xuất hiện trong các đề khác nhau.
    public SaveResult save(Long userId, Long attemptId, Map<String, String> submitted, boolean pause, boolean submit) { // submitted = form gửi lên, pause = lưu và thoát, submit = nộp
        ExamAttempt attempt = owned(userId, attemptId); // lượt của user (khoá dòng)
        if (attempt.getCompletedAt() != null) return saved(attempt); // đã nộp thì trả trạng thái
        if (!resumable(attempt)) { // hết hạn / hết giờ
            finish(attempt); // nộp với đáp án đã lưu
            return saved(attempt); // trả trạng thái
        }
        boolean running = attempt.getLastActiveAt() != null; // đồng hồ đang chạy không
        checkpoint(attempt); // chốt giây còn lại
        if (submitted != null && submitted.containsKey("remainingSeconds")) { // trình duyệt gửi kèm giây còn lại
            try {
                int clientSeconds = Integer.parseInt(submitted.get("remainingSeconds")); // đọc số giây
                if (clientSeconds >= 0 && clientSeconds <= attempt.getRemainingSeconds()) { // chỉ nhận nếu không lớn hơn giây server
                    attempt.setRemainingSeconds(clientSeconds); // cập nhật đồng hồ
                    saveCurrentSkillSeconds(attempt); // lưu vào cột giây của phần hiện tại
                }
            } catch (Exception ignored) {} // số sai thì bỏ qua
        }
        Map<String, String> answers = read(attempt); // câu trả lời đã lưu
        Exam exam = exam(attempt); // nạp đề
        Map<String,String> lockedAnswers = CheckedAnswers.read(attempt.getCheckedAnswersJson()); // các câu đã khoá bằng nút Kiểm tra (CheckedAnswers)
        for (ExamItem item : exam.getItems()) { // duyệt câu trắc nghiệm của đề
            String key = "q" + item.getId(); // key "q<ExamItem.id>"
            if (lockedAnswers.containsKey(key)) { answers.put(key, lockedAnswers.get(key)); continue; } // câu đã khoá: giữ đáp án đã khoá
            if (!submitted.containsKey(key)) continue; // form không gửi câu này thì giữ nguyên
            String value = submitted.get(key); // giá trị gửi lên
            if (value != null && value.matches("[1-4]")) answers.put(key, value); // 1..4 thì lưu
            else answers.remove(key); // khác thì xoá lựa chọn
        }
        for (WritingPrompt prompt : exam.writingPrompts()) { // duyệt câu Viết
            String key = "w" + prompt.getId(); // key "w<id>"
            if (!submitted.containsKey(key)) continue; // không gửi thì giữ nguyên
            String value = Optional.ofNullable(submitted.get(key)).orElse("").trim(); // bài viết đã trim
            if (value.length() > 6000) throw new ExamDomainException("Bài Viết không được vượt quá 6000 ký tự mỗi câu."); // quá 6000 ký tự -> lỗi
            if (value.isEmpty()) answers.remove(key); // rỗng thì xoá
            else answers.put(key, value); // có nội dung thì lưu
        }
        try { attempt.setAnswersJson(JSON.writeValueAsString(answers)); } // ghi map ra answersJson
        catch (Exception e) { throw new IllegalStateException("Không lưu được câu trả lời.", e); } // lỗi ghi JSON
        // Nếu Lưu và thoát mà chưa làm câu nào và chưa đánh cờ thì xóa lượt, không lưu "Đang làm dở"
        if (pause && !submit) { // lưu và thoát (không nộp)
            boolean hasAnswer = answers.values().stream().anyMatch(v -> v != null && !v.isBlank()); // có câu trả lời nào không
            boolean hasFlag = submitted != null && submitted.keySet().stream().anyMatch(k -> k.startsWith("flag_")); // có đánh dấu cờ câu nào không
            if (!hasAnswer && !hasFlag) { // chưa làm gì
                Exam ex = exam(attempt); // nạp đề
                String bUrl = "/exam?track=" + (ex.getTrack() == Track.TOPIK_I ? "I" : "II") // link quay về thư viện
                        + "&kind=" + ex.getKind().name().toLowerCase(Locale.ROOT); // kèm loại đề
                attempts.delete(attempt); // xoá lượt rỗng
                return new SaveResult(0, false, bUrl, true); // báo trình duyệt lượt đã bị xoá
            }
        }
        attempt.setLastActiveAt(!pause && running ? LocalDateTime.now() : null); // tiếp tục chạy đồng hồ nếu không tạm dừng
        if (submit) { // nộp bài
            Exam ex = exam(attempt); // nạp đề
            if (ex.getKind() == ExamKind.FULL) { // Full Mock
                Skill next = nextSkill(attempt); // phần kế tiếp
                if (next != null) { // còn phần sau
                    switchToSkill(attempt, next); // chuyển phần
                    return new SaveResult(attempt.getRemainingSeconds(), false, "/lam-bai/" + attempt.getId(), false); // trình duyệt tải lại /lam-bai để làm phần sau
                }
            }
            finish(attempt); // nộp bài: chấm trắc nghiệm qua finish()
            gradeWritingWithAiForAttempt(userId, attempt); // gửi bài Viết cho AI chấm qua gradeWritingWithAiForAttempt()
            return saved(attempt); // trả trạng thái đã nộp
        } else { // trường hợp còn lại
            Exam ex = exam(attempt); // autosave
            if (!pause && attempt.getRemainingSeconds() <= 0 && ex.getKind() == ExamKind.FULL) { // hết giờ phần hiện tại của Full Mock
                Skill next = nextSkill(attempt); // phần kế tiếp
                if (next != null) { // còn phần sau
                    switchToSkill(attempt, next); // chuyển phần
                    return new SaveResult(attempt.getRemainingSeconds(), false, "/lam-bai/" + attempt.getId(), false); // trả link làm tiếp
                } else {
                    finish(attempt); // hết phần
                    return saved(attempt); // nộp bài
                }
            }
            attempts.saveAndFlush(attempt); // UPDATE lượt
        }
        return saved(attempt); // trả trạng thái
    }

    // ===== PHẦN THI KẾ TIẾP CỦA FULL MOCK =====
    // Gọi từ play(), save()
    public Skill nextSkill(ExamAttempt attempt) {
        Exam exam = exam(attempt); // nạp đề
        if (exam.getKind() != ExamKind.FULL) return null; // Mini Test không có phần sau
        List<Skill> avail = availableSkills(exam); // các phần có trong đề
        if (avail.size() <= 1) return null; // chỉ 1 phần
        Skill current = attempt.getCurrentSkill(); // phần hiện tại
        if (current == null) return avail.get(0); // chưa có thì lấy phần đầu
        int idx = avail.indexOf(current); // vị trí phần hiện tại
        if (idx >= 0 && idx + 1 < avail.size()) { // còn phần sau
            return avail.get(idx + 1); // trả phần sau
        }
        return null; // hết phần
    }

    // ===== Hàm phụ: CHUYỂN SANG PHẦN THI KHÁC =====
    // Gọi từ play(), save()
    private void switchToSkill(ExamAttempt attempt, Skill next) {
        Exam exam = exam(attempt); // nạp đề
        saveCurrentSkillSeconds(attempt); // lưu giây còn lại của phần cũ
        attempt.setCurrentSkill(next); // đặt phần mới
        int nextSec = getSkillSeconds(attempt, next, exam); // giây của phần mới
        attempt.setRemainingSeconds(nextSec); // đồng hồ = giây phần mới
        saveCurrentSkillSeconds(attempt); // lưu giây vào cột của phần mới
        attempt.setLastActiveAt(LocalDateTime.now()); // bắt đầu tính giờ
        attempts.saveAndFlush(attempt); // UPDATE lượt
    }

    // Hàm phụ: lưu giây còn lại vào cột của phần hiện tại. Gọi từ save(), switchToSkill()
    private void saveCurrentSkillSeconds(ExamAttempt attempt) {
        Skill cur = attempt.getCurrentSkill(); // phần hiện tại
        if (cur == null) return; // không có thì bỏ
        int sec = attempt.getRemainingSeconds(); // giây còn lại
        if (cur == Skill.LISTENING) attempt.setListeningSeconds(sec); // phần Nghe
        else if (cur == Skill.READING) attempt.setReadingSeconds(sec); // phần Đọc
        else if (cur == Skill.WRITING) attempt.setWritingSeconds(sec); // phần Viết
    }

    // Hàm phụ: số giây của 1 phần (đã lưu, không có thì theo phút của đề). Gọi từ start(), switchToSkill()
    private int getSkillSeconds(ExamAttempt attempt, Skill skill, Exam exam) {
        if (skill == Skill.LISTENING) { // phần Nghe
            return attempt.getListeningSeconds() != null && attempt.getListeningSeconds() > 0 // đã có giây lưu
                    ? attempt.getListeningSeconds() : (exam.getListeningMinutes() > 0 ? exam.getListeningMinutes() * 60 : 60 * 60); // dùng giây lưu, không thì phút đề (mặc định 60)
        } else if (skill == Skill.READING) { // phần Đọc
            return attempt.getReadingSeconds() != null && attempt.getReadingSeconds() > 0 // đã có giây lưu
                    ? attempt.getReadingSeconds() : (exam.getReadingMinutes() > 0 ? exam.getReadingMinutes() * 60 : 70 * 60); // mặc định 70 phút
        } else if (skill == Skill.WRITING) { // phần Viết
            return attempt.getWritingSeconds() != null && attempt.getWritingSeconds() > 0 // đã có giây lưu
                    ? attempt.getWritingSeconds() : (exam.getWritingMinutes() > 0 ? exam.getWritingMinutes() * 60 : 50 * 60); // mặc định 50 phút
        }
        return 0; // kỹ năng khác
    }

    // ===== NÚT "KIỂM TRA" 1 CÂU =====
    // Gọi từ LearnerExamController (API kiểm tra đáp án 1 câu)
    // API Kiểm tra xác minh quyền/key và giờ; lưu rồi khóa lựa chọn, trả lời giải. Điểm chỉ chốt khi nộp bài.
    public com.hottopik.dto.QuestionFeedback check(Long userId, Long attemptId, String key, int selected) { // key = "q<ExamItem.id>", selected = phương án chọn
        ExamAttempt attempt = owned(userId, attemptId); // lượt của user
        if (selected < 1 || selected > 4) throw new ResponseStatusException(HttpStatus.BAD_REQUEST); // phương án ngoài 1..4 -> 400
        ExamItem item = exam(attempt).getItems().stream().filter(i -> ("q" + i.getId()).equals(key)) // tìm câu theo key trong đề
                .findFirst().orElseThrow(this::notFound); // không có -> 404
        if (attempt.getCompletedAt() != null || !resumable(attempt)) throw new ExamDomainException("Bài đã kết thúc."); // bài đã kết thúc -> lỗi
        checkpoint(attempt); // chốt giờ
        Map<String,String> locked = CheckedAnswers.read(attempt.getCheckedAnswersJson()); // các câu đã khoá
        locked.putIfAbsent(key, String.valueOf(selected)); // khoá lựa chọn lần đầu (không đổi được nữa)
        selected = Integer.parseInt(locked.get(key)); // dùng lựa chọn đã khoá
        attempt.setCheckedAnswersJson(CheckedAnswers.write(locked)); // lưu lại checkedAnswersJson
        Map<String,String> answers = read(attempt); answers.put(key, String.valueOf(selected)); // đồng bộ vào answersJson
        attempt.setAnswersJson(CheckedAnswers.write(answers)); // ghi answersJson
        Question q = item.getQuestion(); // câu trong ngân hàng
        return new com.hottopik.dto.QuestionFeedback(q.getAnswerIndex(), q.getAnswerIndex() == selected, // trả QuestionFeedback: đáp án, đúng/sai
                q.getExplanationVi(), item.getSection() == Skill.LISTENING ? q.getGroup().getScriptKo() : null, null, selected); // giải thích, lời thoại (nếu là câu Nghe), lựa chọn
    }

    // Hàm phụ: dựng SaveResult với link về thư viện. Gọi từ save()
    private SaveResult saved(ExamAttempt attempt) {
        Exam exam = attempt.getExam(); // đề của lượt
        return new SaveResult(attempt.getRemainingSeconds(), attempt.getCompletedAt() != null, // giây còn lại, đã nộp chưa
                "/exam?track=" + (exam.getTrack() == Track.TOPIK_I ? "I" : "II") // link /exam theo cấp thi
                        + "&kind=" + exam.getKind().name().toLowerCase(Locale.ROOT)); // và loại đề
    }

    // ===== Hàm phụ: DỰNG DỮ LIỆU TRANG LÀM BÀI / KẾT QUẢ =====
    // Gọi từ play(), result()
    // Dựng DTO cho template theo thứ tự kỹ năng và số câu; phục hồi lựa chọn từ answersJson.
    // result=false che đáp án/giải thích/lời thoại trong dữ liệu trang làm bài; nút Kiểm tra lấy riêng qua API.
    // result=true bổ sung lời giải/bài mẫu và lịch sử đã nộp của chính user + examId.
    private Paper paper(ExamAttempt attempt, boolean result) { // result = true khi xem kết quả
        Exam exam = exam(attempt); // nạp đề
        Map<String, String> answers = read(attempt); // câu trả lời đã lưu
        Skill currentSkill = attempt.getCurrentSkill(); // phần hiện tại
        if (currentSkill == null && exam.getKind() == ExamKind.FULL) { // Full Mock chưa có phần hiện tại
            List<Skill> avail = availableSkills(exam); // các phần có trong đề
            currentSkill = avail.isEmpty() ? Skill.LISTENING : avail.get(0); // lấy phần đầu
        }
        final Skill curSkill = currentSkill; // biến final cho lambda
        List<QuestionView> questions = exam.getItems().stream() // dựng danh sách câu trắc nghiệm
                .filter(i -> result || exam.getKind() != ExamKind.FULL || i.getSection() == curSkill) // làm bài Full Mock: chỉ hiện câu của phần hiện tại
                .sorted(Comparator.comparingInt((ExamItem i) -> sectionOrder(exam, i.getSection())).thenComparingInt(ExamItem::getNo)) // sắp theo thứ tự phần rồi số câu
                .map(i -> { // chuyển từng ExamItem
                    Question q = i.getQuestion(); // câu trong ngân hàng
                    QuestionGroup g = q.getGroup(); // nhóm câu (đoạn nghe / đoạn văn)
                    if (g == null) { // chưa có nhóm
                        throw new ExamDomainException("Đề này còn câu chưa gắn nhóm nghe hoặc đọc, nên chưa mở được."); // báo lỗi đề lỗi dữ liệu
                    }
                    String key = "q" + i.getId(); // key "q<ExamItem.id>"
                    return new QuestionView(q.getId(), i.getNo(), key, i.getSection(), i.getSection().getLabel() + " · Câu " + i.getNo(), // id, số câu, key, kỹ năng, nhãn
                            QuestionTypeCatalog.resolve(exam.getTrack(), i.getSection(), i.getNo()).map(QuestionTypeDef::instructionKo).orElse(""), // hướng dẫn của dạng (QuestionTypeCatalog)
                            q.getPromptKo(), g.getPassageKo(), media(g.getSource(), g.getAudioFile()), media(g.getSource(), g.getImageFile()), // đề, đoạn văn, link file nghe, link ảnh qua media()
                            q.options().stream().map(o -> new Choice(o, isImage(o) ? media(q.getSource(), o) : null)).toList(), // phương án; phương án là file ảnh thì tạo link
                            answers.get(key), result ? q.getAnswerIndex() : null, // lựa chọn đã lưu; đáp án chỉ khi xem kết quả
                            result ? q.getExplanationVi() : null, result ? g.getScriptKo() : null); // giải thích + lời thoại chỉ khi xem kết quả
                }).toList(); // ra danh sách
        var reviews = result ? writingSubmissions.examSubmissions(attempt.getUserId(), attempt.getId()) // kết quả chấm bài Viết (chỉ khi xem kết quả)
                : Map.<Long, com.hottopik.dto.WritingSubmissionDTO>of(); // làm bài thì rỗng
        List<WritingView> writing = (result || exam.getKind() != ExamKind.FULL || curSkill == Skill.WRITING) // hiện câu Viết khi xem kết quả, Mini Viết, hoặc đang ở phần Viết
                ? exam.writingPrompts().stream().map(p -> { // chuyển từng đề Viết
                    var review = reviews.get(p.getId()); // bài chấm của câu
                    boolean graded = review != null && review.getTotalScore() != null; // đã có điểm
                    boolean hasAns = com.hottopik.service.WritingSubmissionService.hasAnswer(p.getNo(), answers.get("w" + p.getId())); // có bài viết
                    String model; // bài mẫu hiển thị
                    if (graded) { // đã chấm
                        model = review.getModelAnswer(); // lấy bài mẫu từ bài chấm
                    } else if (result) { // xem kết quả
                        if (p.getNo() <= 52) { // câu 51–52
                            model = (p.getKeys1() != null && p.getKeys2() != null ? "㉠ " + p.getKeys1() + "\n㉡ " + p.getKeys2() : p.getModelAnswer()); // hiện đáp án ㉠/㉡ hoặc bài mẫu
                        } else {
                            // Câu 53 & 54: nếu để trống thì KHÔNG CÓ đáp án tham khảo
                            model = hasAns ? p.getModelAnswer() : null; // câu 53–54 chỉ hiện bài mẫu khi có viết
                        }
                    } else { // trường hợp còn lại
                        model = null; // đang làm bài: không hiện
                    }
                    return new WritingView(p.getId(), "w" + p.getId(), p.getNo(), p.getPromptKo(), // dựng WritingView
                            media(p.getSource(), p.getChartImage()), chart(p.getChartJson()), answers.get("w" + p.getId()), // ảnh biểu đồ, dữ liệu biểu đồ, bài đã viết
                            model, (graded || (result && hasAns)) ? p.getRubricNote() : null, p.getKeys1(), p.getKeys2()); // bài mẫu, tiêu chí chấm, đáp án ㉠/㉡
                }).toList() : List.of(); // không hiện phần Viết
        // Do not expose the entity's question associations (or their answer keys) to the browser.
        List<ExamAttempt> history = result ? attempts.findByUserIdOrderByStartedAtDescIdDesc(attempt.getUserId()).stream() // lịch sử các lượt đã nộp (khi xem kết quả)
                .filter(a -> a.getExam().getId().equals(exam.getId()) && a.getCompletedAt() != null).toList() : List.of(); // cùng đề và đã nộp
        return new Paper(attempt, exam.getName(), exam.getTrack(), exam.getKind(), remaining(attempt), questions, writing, history); // trả Paper cho controller -> template
    }

    // ===== Hàm phụ: NỘP BÀI =====
    // Gọi từ play(), save()
    // Tính số MC đúng từ đáp án ngân hàng tại server, ghi completedAt và dừng giờ; bài Viết chỉ được giữ nội dung.
    private void finish(ExamAttempt attempt) {
        checkpoint(attempt); // chốt giờ
        Map<String, String> answers = read(attempt); // câu trả lời
        Exam exam = exam(attempt); // nạp đề
        attempt.setCorrect((int) exam.getItems().stream() // số câu đúng = so đáp án ngân hàng
                .filter(i -> Integer.toString(i.getQuestion().getAnswerIndex()).equals(answers.get("q" + i.getId()))).count()); // với lựa chọn đã lưu
        attempt.setCompletedAt(LocalDateTime.now()); // thời điểm nộp
        attempt.setLastActiveAt(null); // dừng đồng hồ
        attempts.saveAndFlush(attempt); // UPDATE lượt
        if (coinService != null && attempt.getUserId() != null) { // có CoinService và user
            int mcAnswered = (int) exam.getItems().stream() // số câu trắc nghiệm đã trả lời
                    .filter(i -> { // lọc câu
                        String v = answers.get("q" + i.getId()); // lựa chọn
                        return v != null && !v.isBlank(); // có chọn
                    }).count(); // đếm
            int writingAnswered = (int) exam.writingPrompts().stream() // số câu Viết có nội dung
                    .filter(p -> com.hottopik.service.WritingSubmissionService.hasAnswer(p.getNo(), answers.get("w" + p.getId()))) // theo WritingSubmissionService.hasAnswer()
                    .count();
            int totalItems = exam.getItems().size() + exam.writingPrompts().size(); // tổng số câu
            coinService.earnExamReward(attempt.getUserId(), exam, mcAnswered + writingAnswered, totalItems); // thưởng xu theo tỉ lệ làm bài (CoinService.earnExamReward)
            if (mcAnswered + writingAnswered > 0) { // có làm ít nhất 1 câu
                coinService.earnDailyActiveReward(attempt.getUserId()); // thưởng xu hoạt động trong ngày
            }
        }
    }

    // ===== GỬI BÀI VIẾT CHO AI CHẤM =====
    // Gọi từ save() khi nộp bài
    public void gradeWritingWithAiForAttempt(Long userId, ExamAttempt attempt) {
        if (userId == null || attempt == null) return; // thiếu dữ liệu thì bỏ
        Exam ex = exam(attempt); // nạp đề
        if (ex.writingPrompts().isEmpty()) return; // đề không có phần Viết
        Map<String, String> answers = read(attempt); // câu trả lời
        com.hottopik.dto.UserDTO user = (userService != null) ? userService.findById(userId).orElse(null) : null; // lấy UserDTO qua UserService.findById()
        if (user == null) return; // không có user
        for (WritingPrompt p : ex.writingPrompts()) { // duyệt câu Viết
            String ans = answers.get("w" + p.getId()); // bài viết
            if (com.hottopik.service.WritingSubmissionService.hasAnswer(p.getNo(), ans)) { // có nội dung
                try { // bắt lỗi cho khối lệnh bên dưới
                    writingSubmissions.submitExamWithAi(user, p.getId(), ans, attempt.getId(), ex.getName()); // tạo bài chấm AI qua WritingSubmissionService.submitExamWithAi()
                } catch (Exception ignored) {} // lỗi AI không chặn việc nộp bài
            }
        }
    }

    // ===== KIỂM TRA QUYỀN ĐỌC FILE MEDIA =====
    // Gọi từ LearnerExamController (/exam/media/{sourceId}/{file})
    @Transactional(readOnly = true) // chỉ đọc
    public boolean canReadMedia(Long userId, Long sourceId) { // sourceId = nguồn đề chứa file
        if (userId == null) return false; // khách không được đọc
        Set<Long> allowed = exams.findAllForLibrary().stream().filter(LearnerExamService::published) // các đề đang phát hành
                .map(Exam::getId).collect(Collectors.toSet()); // lấy id
        attempts.findByUserIdOrderByStartedAtDescIdDesc(userId).forEach(a -> allowed.add(a.getExam().getId())); // thêm các đề user đã từng làm
        return allowed.stream().map(id -> exams.findForComposerById(id).orElseThrow()).anyMatch(e -> // có đề nào dùng nguồn này
                e.getItems().stream().anyMatch(i -> sameSource(i.getQuestion().getSource(), sourceId) // câu trắc nghiệm thuộc nguồn
                        || sameSource(i.getQuestion().getGroup().getSource(), sourceId)) // hoặc nhóm câu thuộc nguồn
                || e.writingPrompts().stream().anyMatch(p -> sameSource(p.getSource(), sourceId))); // hoặc đề Viết thuộc nguồn
    }

    // Hàm phụ: nguồn đề có đúng id không. Gọi từ canReadMedia()
    private static boolean sameSource(ExamSource source, Long sourceId) {
        return source != null && sourceId.equals(source.getId()); // so id
    }

    // ===== Hàm phụ: CHỐT ĐỒNG HỒ =====
    // Gọi từ play(), save(), check(), finish()
    // remaining() trừ thời gian server từ lastActiveAt; checkpoint lưu số giây còn lại rồi xóa mốc chạy, tránh trừ hai lần.
    private void checkpoint(ExamAttempt attempt) {
        attempt.setRemainingSeconds(remaining(attempt)); // lưu số giây còn lại
        attempt.setLastActiveAt(null); // xoá mốc đang chạy
    }

    // Hàm phụ: số giây còn lại = giây đã lưu - thời gian trôi từ lastActiveAt
    private int remaining(ExamAttempt attempt) {
        long elapsed = attempt.getLastActiveAt() == null ? 0 : Math.max(0, Duration.between(attempt.getLastActiveAt(), LocalDateTime.now()).getSeconds()); // số giây trôi qua (0 nếu đang dừng)
        return (int) Math.max(0, attempt.getRemainingSeconds() - elapsed); // không âm
    }

    // ===== Hàm phụ: LƯỢT CÒN LÀM TIẾP ĐƯỢC? =====
    // Gọi từ library(), start(), play(), save(), check()
    // Làm tiếp được khi chưa nộp, còn giây và chưa quá 7 ngày từ lúc bắt đầu; đồng hồ trình duyệt không quyết định quyền này.
    private boolean resumable(ExamAttempt attempt) {
        return attempt.getCompletedAt() == null && attempt.getStartedAt().plusDays(7).isAfter(LocalDateTime.now()) && remaining(attempt) > 0; // chưa nộp, chưa quá 7 ngày, còn giây
    }

    // Hàm phụ: lấy lượt thuộc user (SELECT FOR UPDATE), không có thì 404
    private ExamAttempt owned(Long userId, Long id) {
        requireUser(userId); // bắt buộc đăng nhập
        return attempts.findOwnedForUpdate(id, userId).orElseThrow(this::notFound); // query findOwnedForUpdate theo id + userId
    }

    // Hàm phụ: nạp đề đầy đủ của lượt
    private Exam exam(ExamAttempt attempt) {
        return exams.findForComposerById(attempt.getExam().getId()).orElseThrow(this::notFound); // SELECT đề kèm câu
    }

    // Hàm phụ: đề học viên được thấy. Gọi từ library(), start(), canReadMedia()
    private static boolean published(Exam e) {
        return e.getStatus() == ExamStatus.PUBLISHED // đang phát hành
                || (e.getStatus() == ExamStatus.PENDING_APPROVAL && "ARCHIVE".equals(e.getPendingAction())); // hoặc đang chờ lưu trữ
    }

    // Hàm phụ: đề đủ dữ liệu để làm. Gọi từ library(), start(), getFreeMockExamId()
    private static boolean usable(Exam e) {
        return e.questionCount() > 0 && (e.getSource() == null || (!e.getSource().isAssessment() && e.getSource().getStatus() == SourceStatus.ACTIVE)) // có câu; nguồn đề không phải đánh giá và đang ACTIVE
                && e.getItems().stream().allMatch(i -> i.getQuestion().getStatus() == QuestionStatus.ACTIVE // mọi câu ACTIVE
                && i.getQuestion().getPurpose() != QuestionPurpose.ASSESSMENT) // và không dành cho đánh giá
                && e.writingPrompts().stream().allMatch(p -> p.getStatus() == QuestionStatus.ACTIVE); // mọi đề Viết ACTIVE
    }

    // ===== CÁC PHẦN THI CÓ TRONG ĐỀ =====
    // Gọi nội bộ và từ LearnerExamController (thanh chuyển phần)
    public static List<Skill> availableSkills(Exam exam) {
        if (exam == null) return List.of(); // không có đề
        List<Skill> skills = new ArrayList<>(); // danh sách phần
        if (exam.getKind() != ExamKind.FULL) { // Mini Test
            skills.add(switch (exam.getKind()) { // 1 phần theo loại đề
                case LISTENING -> Skill.LISTENING; // Mini Nghe
                case READING -> Skill.READING; // Mini Đọc
                case WRITING -> Skill.WRITING; // Mini Viết
                default -> Skill.READING; // mặc định
            });
            return skills; // trả 1 phần
        }
        if (exam.getItems() != null && exam.getItems().stream().anyMatch(i -> i.getSection() == Skill.LISTENING)) { // có câu Nghe
            skills.add(Skill.LISTENING); // thêm Nghe
        }
        if (exam.getItems() != null && exam.getItems().stream().anyMatch(i -> i.getSection() == Skill.READING)) { // có câu Đọc
            skills.add(Skill.READING); // thêm Đọc
        }
        if (exam.getTrack() == Track.TOPIK_II && exam.writingPrompts() != null && !exam.writingPrompts().isEmpty()) { // TOPIK II có đề Viết
            skills.add(Skill.WRITING); // thêm Viết
        }
        return skills; // trả theo thứ tự Nghe, Đọc, Viết
    }

    // Hàm phụ: tổng phút của đề. Gọi từ library(), start()
    private static int minutes(Exam e) {
        if (e.getKind() != ExamKind.FULL) return Math.max(1, e.totalMinutes()); // Mini: tổng phút (tối thiểu 1)
        int listen = e.getItems().stream().anyMatch(i -> i.getSection() == Skill.LISTENING) // có phần Nghe
                ? (e.getListeningMinutes() > 0 ? e.getListeningMinutes() : 60) : 0; // phút Nghe (mặc định 60)
        int read = e.getItems().stream().anyMatch(i -> i.getSection() == Skill.READING) // có phần Đọc
                ? (e.getReadingMinutes() > 0 ? e.getReadingMinutes() : 70) : 0; // phút Đọc (mặc định 70)
        int write = (e.getTrack() == Track.TOPIK_II && !e.writingPrompts().isEmpty()) // có phần Viết
                ? (e.getWritingMinutes() > 0 ? e.getWritingMinutes() : 50) : 0; // phút Viết (mặc định 50)
        return Math.max(1, listen + read + write); // cộng lại
    }

    // Hàm phụ: nhãn các phần thi "Nghe · Đọc · Viết". Gọi từ library()
    private static String sectionLabels(Exam e) {
        List<Skill> skills = availableSkills(e); // các phần có trong đề
        if (skills.isEmpty()) return e.getKind().name(); // không có thì dùng tên loại đề
        return skills.stream().map(Skill::getLabel).collect(Collectors.joining(" · ")); // nối nhãn
    }

    // Hàm phụ: thứ tự phần thi để sắp câu. Gọi từ paper()
    private static int sectionOrder(Exam exam, Skill skill) {
        return QuestionTypeCatalog.sections(exam.getTrack()).stream().map(QuestionTypeCatalog.Section::skill).toList().indexOf(skill); // vị trí kỹ năng trong danh sách phần chuẩn
    }

    // Hàm phụ: đọc answersJson thành Map key -> câu trả lời
    private Map<String, String> read(ExamAttempt attempt) {
        try { return JSON.readValue(attempt.getAnswersJson(), new TypeReference<LinkedHashMap<String, String>>() {}); } // Jackson đọc JSON
        catch (Exception e) { throw new IllegalStateException("Không đọc được câu trả lời đã lưu.", e); } // lỗi JSON
    }

    // Hàm phụ: link media /exam/media/{sourceId}/{file}. Gọi từ paper()
    private static String media(ExamSource source, String filename) {
        if (source == null || filename == null || filename.isBlank()) return null; // thiếu dữ liệu
        String encoded = java.net.URLEncoder.encode(filename, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"); // mã hoá tên file
        return "/exam/media/" + source.getId() + "/" + encoded; // link do LearnerExamController phục vụ
    }

    // Hàm phụ: phương án là file ảnh?
    private static boolean isImage(String option) {
        return option != null && option.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|gif|webp)$"); // đuôi png/jpg/gif/webp
    }

    // Hàm phụ: chart_json -> danh sách {label, value}. Gọi từ paper()
    private static List<Map<String, Object>> chart(String json) {
        if (json == null || json.isBlank()) return List.of(); // không có biểu đồ
        try { // thử đọc
            List<Map<String, Object>> rows = new ArrayList<>(); // kết quả
            for (com.fasterxml.jackson.databind.JsonNode row : JSON.readTree(json)) { // duyệt từng phần tử JSON
                if (row.isArray() && row.size() >= 2) rows.add(Map.of("label", row.get(0).asText(), "value", row.get(1).asText())); // dạng ["nhãn", số]
                else if (row.isObject()) rows.add(Map.of("label", row.path("label").asText(), "value", row.path("value").asText())); // dạng {label, value}
            }
            return rows; // trả danh sách
        }
        catch (Exception e) { return List.of(); } // JSON lỗi thì rỗng
    }

    // Hàm phụ: bắt buộc đăng nhập
    private static void requireUser(Long userId) {
        if (userId == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để làm bài."); // chưa đăng nhập -> 401
    }

    // Hàm phụ: lỗi 404 không tìm thấy bài làm
    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài làm."); // tạo exception 404
    }
}
