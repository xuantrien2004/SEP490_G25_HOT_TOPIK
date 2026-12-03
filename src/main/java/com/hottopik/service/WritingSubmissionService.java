package com.hottopik.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hottopik.dto.UserDTO;
import com.hottopik.dto.WritingSubmissionDTO;
import com.hottopik.dto.WritingSubmissionDTO.CriterionScore;
import com.hottopik.entity.WritingSubmission;
import com.hottopik.entity.UserNotification;
import com.hottopik.entity.exam.WritingPrompt;
import com.hottopik.repository.WritingSubmissionRepository;
import com.hottopik.repository.UserNotificationRepository;
import com.hottopik.repository.exam.WritingPromptRepository;
import com.hottopik.entity.exam.QuestionStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@Transactional
public class WritingSubmissionService {
    private final WritingSubmissionRepository submissions;
    private final WritingPromptRepository prompts;
    private final com.hottopik.repository.UserRepository users;
    private final UserNotificationRepository notifications;
    private final ObjectMapper json;
    private final com.hottopik.service.ai.AiGradingService aiGradingService;
    private final com.hottopik.service.LearnerQuotaService quotaService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CoinService coinService;
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @org.springframework.beans.factory.annotation.Autowired
    public WritingSubmissionService(WritingSubmissionRepository submissions,
                                    WritingPromptRepository prompts,
                                    com.hottopik.repository.UserRepository users,
                                    UserNotificationRepository notifications,
                                    ObjectMapper json,
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) com.hottopik.service.ai.AiGradingService aiGradingService,
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) com.hottopik.service.LearnerQuotaService quotaService) {
        this.submissions = submissions;
        this.prompts = prompts;
        this.users = users;
        this.notifications = notifications;
        this.json = json;
        this.aiGradingService = aiGradingService;
        this.quotaService = quotaService;
    }

    public WritingSubmissionService(WritingSubmissionRepository submissions,
                                    WritingPromptRepository prompts,
                                    com.hottopik.repository.UserRepository users,
                                    UserNotificationRepository notifications,
                                    ObjectMapper json) {
        this(submissions, prompts, users, notifications, json, null, null);
    }

    @Transactional(readOnly = true)
    public List<WritingSubmissionDTO> getAllSubmissions() {
        return submissions.findAll().stream().map(this::decode).filter(s -> !"submitted".equals(s.getStatus())).toList();
    }
    @Transactional(readOnly = true)
    public List<WritingSubmissionDTO> getSubmissionsByLearner(Long userId) {
        return submissions.findByLearnerId(userId).stream().map(this::decode)
                .sorted(Comparator.comparing((WritingSubmissionDTO s) -> LocalDateTime.parse(s.getSubmittedAt(), FMT)).reversed()).toList();
    }
    @Transactional(readOnly = true)
    public List<WritingSubmissionDTO> getPracticeSubmissionsByLearner(Long userId) {
        return getSubmissionsByLearner(userId).stream()
                .filter(s -> "submitted".equalsIgnoreCase(s.getStatus())).toList();
    }
    @Transactional(readOnly = true)
    public Optional<WritingSubmissionDTO> getById(String id) {
        Long key = submissionKey(id);
        return key == null ? Optional.empty() : submissions.findById(key).map(this::decode);
    }
    public WritingSubmissionDTO owned(String id, Long learnerId) {
        WritingSubmissionDTO s = getById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!Objects.equals(s.getLearnerId(), learnerId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return s;
    }
    public WritingSubmissionDTO submit(UserDTO user, Long promptId, String answer, boolean teacher) {
        return submit(user, promptId, answer, teacher, null, null);
    }
    /** Caller khóa và xác minh lượt thi; chỉ nhận nội dung đã lưu của chính lượt đó. */
    public WritingSubmissionDTO submitExam(UserDTO user, Long promptId, String answer, Long attemptId, String title) {
        if (!user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gửi Giáo viên chấm là quyền lợi VIP.");
        if (quotaService != null) {
            var teacherQuota = quotaService.getTeacherReviewQuota(user);
            if (!teacherQuota.canSubmit()) throw new IllegalArgumentException(teacherQuota.message());
        }
        WritingPrompt p = prompts.findById(promptId).orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng."));
        WritingSubmissionDTO thisAttemptSub = examSubmissions(user.getId(), attemptId).get(promptId);
        String reason = examSendBlockReason(thisAttemptSub,
                sentToTeacherByPrompt(user.getId()).get(promptId), p.getNo(), answer);
        if (reason != null) throw new IllegalArgumentException(reason);
        // Nếu bài trong lượt thi đã có (ví dụ đã chấm AI ở trạng thái "submitted"), chỉ cần chuyển sang "waiting" cho Giáo viên
        if (thisAttemptSub != null && "submitted".equalsIgnoreCase(thisAttemptSub.getStatus())
                && (thisAttemptSub.getRejectReason() == null || thisAttemptSub.getRejectReason().isBlank())) {
            WritingSubmission e = locked(thisAttemptSub.getId());
            WritingSubmissionDTO s = decode(e);
            s.setStatus("waiting");
            s.setDueDeadline("Đang chờ Giáo viên nhận chấm");
            save(e, s);
            return s;
        }
        return submit(user, promptId, answer, true, attemptId, title);
    }

    public WritingSubmissionDTO submitExamWithAi(UserDTO user, Long promptId, String answer, Long attemptId, String title) {
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE)
                .orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng."));
        if (!hasAnswer(p.getNo(), answer)) {
            return null;
        }
        WritingSubmissionDTO thisAttemptSub = examSubmissions(user.getId(), attemptId).get(promptId);
        if (thisAttemptSub != null) {
            WritingSubmission e = locked(thisAttemptSub.getId());
            WritingSubmissionDTO s = decode(e);
            if (aiGradingService != null && s.getAiScore() == null) {
                boolean canGrade = true;
                if (quotaService != null) {
                    var aiQuota = quotaService.getAiWritingQuota(user, p.getNo());
                    canGrade = aiQuota.canGrade();
                }
                if (canGrade) {
                    try {
                        aiGradingService.gradeSubmission(s, p);
                        if (quotaService != null) quotaService.consumeAiWritingQuota(user);
                        save(e, s);
                    } catch (Exception ignored) {}
                }
            }
            return s;
        }
        return submit(user, promptId, answer, false, attemptId, title);
    }

    /**
     * Quy tắc gửi GV cho một câu Viết của một lượt thi. Trả về lý do bị chặn, hoặc null nếu được gửi.
     * - Bài của chính lượt này đã bị từ chối: phải làm lại đề (lượt mới) mới được gửi lại.
     * - Bài đã chấm AI ("submitted", chưa bị từ chối): ĐƯỢC PHÉP gửi Giáo viên chấm tiếp.
     * - Câu đã gửi/đang chấm/đã chấm (ở bất kỳ lượt nào): không được gửi nữa.
     */
    public static String examSendBlockReason(WritingSubmissionDTO thisAttempt, WritingSubmissionDTO sentAny, int no, String answer) {
        if (isRejectedExamSubmission(thisAttempt))
            return "Giáo viên đã từ chối chấm câu này. Hãy làm lại đề để gửi lại Giáo viên chấm.";
        if (thisAttempt != null && "submitted".equalsIgnoreCase(thisAttempt.getStatus())
                && (thisAttempt.getRejectReason() == null || thisAttempt.getRejectReason().isBlank())) {
            if (!hasAnswer(no, answer)) return "Câu này chưa có nội dung nên không thể gửi Giáo viên chấm.";
            return null; // Cho phép gửi Giáo viên sau khi AI đã chấm!
        }
        WritingSubmissionDTO sent = thisAttempt != null ? thisAttempt : sentAny;
        if (sent != null)
            return "graded".equalsIgnoreCase(sent.getStatus()) ? "Câu này đã được Giáo viên chấm, không thể gửi lại."
                    : "Câu này đã được gửi Giáo viên chấm.";
        if (!hasAnswer(no, answer)) return "Câu này chưa có nội dung nên không thể gửi Giáo viên chấm.";
        return null;
    }

    /** Bài đề thi chỉ ở trạng thái "submitted" sau khi GV từ chối (kể cả bản ghi cũ không lưu rejectReason). */
    public static boolean isRejectedExamSubmission(WritingSubmissionDTO s) {
        return s != null && s.getExamAttemptId() != null && "submitted".equalsIgnoreCase(s.getStatus())
                && s.getRejectReason() != null && !s.getRejectReason().isBlank();
    }
    @Transactional(readOnly = true)
    public Map<Long, WritingSubmissionDTO> examSubmissions(Long userId, Long attemptId) {
        Map<Long, WritingSubmissionDTO> result = new LinkedHashMap<>();
        for (var s : getSubmissionsByLearner(userId))
            if (Objects.equals(attemptId, s.getExamAttemptId())) result.put(s.getPromptId(), s);
        return result;
    }
    /** Map promptId → submission đã gửi GV (bất kể attempt nào) cho user. */
    @Transactional(readOnly = true)
    public Map<Long, WritingSubmissionDTO> sentToTeacherByPrompt(Long userId) {
        Map<Long, WritingSubmissionDTO> result = new LinkedHashMap<>();
        for (var s : getSubmissionsByLearner(userId))
            if (!"submitted".equalsIgnoreCase(s.getStatus()) && !"draft".equalsIgnoreCase(s.getStatus()))
                result.putIfAbsent(s.getPromptId(), s);
        return result;
    }
    @Transactional(readOnly = true)
    public Map<Long, WritingSubmissionDTO> rejectedByPrompt(Long userId) {
        Map<Long, WritingSubmissionDTO> result = new LinkedHashMap<>();
        for (var s : getSubmissionsByLearner(userId))
            if ("submitted".equalsIgnoreCase(s.getStatus()) && s.getRejectReason() != null && !s.getRejectReason().isBlank())
                result.put(s.getPromptId(), s);
        return result;
    }
    public static boolean canResendRejected(WritingSubmissionDTO rejected, String answer) {
        return rejected != null && !normalizeAnswer(rejected.getStudentAnswer()).equals(normalizeAnswer(answer));
    }
    private static String normalizeAnswer(String answer) {
        return Objects.toString(answer, "").replace("\r\n", "\n").replace("\r", "\n").replace("①", "").replace("②", "").trim();
    }
    private WritingSubmissionDTO submit(UserDTO user, Long promptId, String answer, boolean teacher, Long attemptId, String title) {
        if (user.getId() == null || users.findById(user.getId())
                .filter(account -> account.getEmail().equalsIgnoreCase(Objects.toString(user.getEmail(), ""))).isEmpty())
            throw new IllegalArgumentException("Phiên đăng nhập không khớp tài khoản đã lưu trong hệ thống. Vui lòng đăng nhập bằng tài khoản đã đăng ký trước khi nộp bài.");
        if (teacher && !user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gửi Giáo viên chấm là quyền lợi VIP.");
        if (teacher && quotaService != null) {
            var teacherQuota = quotaService.getTeacherReviewQuota(user);
            if (!teacherQuota.canSubmit()) throw new IllegalArgumentException(teacherQuota.message());
        }
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE)
                .orElseThrow(() -> new IllegalArgumentException("Đề viết không còn khả dụng."));
        answer = Objects.toString(answer, "").trim();
        if (p.getNo() < 51 || p.getNo() > 54 || answer.length() > 6000)
            throw new IllegalArgumentException("Bài viết tối đa 6000 ký tự.");
        if (teacher && attemptId == null && !hasAnswer(p.getNo(), answer))
            throw new IllegalArgumentException("Cần có nội dung bài làm để gửi Giáo viên chấm.");
        if (attemptId == null && p.getNo() >= 53 && !hasAnswer(p.getNo(), answer))
            throw new IllegalArgumentException("Câu " + p.getNo() + " không được để trống. Vui lòng viết bài trước khi nộp.");
        WritingSubmissionDTO s = new WritingSubmissionDTO();
        s.setExamAttemptId(attemptId);
        s.setLearnerId(user.getId()); s.setLearnerName(user.getFullName()); s.setLearnerEmail(user.getEmail());
        s.setPromptId(p.getId()); s.setQuestionNo(p.getNo()); s.setPrompt(p.getPromptKo());
        s.setSourceId(p.getSource()==null?null:p.getSource().getId());s.setChartFilename(p.getChartImage());
        s.setHasChart(false);
        if(p.getChartJson()!=null && !p.getChartJson().isBlank()) {
            try {var rows=json.readTree(p.getChartJson());if(rows.isArray())for(var row:rows) {
                s.getChartItems().add(new WritingSubmissionDTO.ChartItem(row.isArray()?row.path(0).asText():row.path("label").asText(),row.isArray()?row.path(1).asDouble():row.path("value").asDouble(),"100%"));
            }s.setHasChart(!s.getChartItems().isEmpty());}catch(Exception ex){throw new IllegalArgumentException("Dữ liệu biểu đồ không hợp lệ.");}
        }
        boolean hasContent = hasAnswer(p.getNo(), answer);
        if (!hasContent) {
            s.setStudentAnswer("");
            s.setWordCount(0);
            s.setTotalScore(null);
            s.setAiScore(null);
            s.setCriteriaScores(new ArrayList<>());
            s.setOverallFeedback(null);
        } else {
            s.setStudentAnswer(answer.trim());
            s.setWordCount(countActualCharacters(p.getNo(), answer));
        }
        s.setModelAnswer(p.getNo() <= 52 ? "㉠ " + Objects.toString(p.getKeys1(), "") + "\n㉡ " + Objects.toString(p.getKeys2(), "") : p.getModelAnswer());
        if (p.getNo() <= 52 && (p.getKeys1() == null || p.getKeys2() == null)) s.setModelAnswer(p.getModelAnswer());
        s.setMaxScore(p.getNo() == 54 ? 50 : p.getNo() == 53 ? 30 : 10);
        if (hasContent && p.getNo() <= 52 && s.getCriteriaScores().isEmpty()) {
            s.setCriteriaScores(new ArrayList<>(List.of(new CriterionScore("Chỗ trống ㉠", 0, 5), new CriterionScore("Chỗ trống ㉡", 0, 5))));
        }
        s.setTitle(attemptId == null ? "Luyện tập · Viết câu " + p.getNo() : title + " · Viết câu " + p.getNo());
        s.setSource(attemptId == null ? "Luyện tập" : "Đề thi");
        s.setSubmittedAt(LocalDateTime.now().format(FMT)); s.setStatus(teacher ? "waiting" : "submitted");
        s.setDueDeadline(teacher ? "Đang chờ Giáo viên nhận chấm" : (hasContent ? "Đã nộp" : "Đã nộp (đáp án tham khảo)"));
        deleteDraft(user.getId(), p.getNo());
        if (!teacher && hasContent) {
            boolean canGrade = true;
            if (quotaService != null) {
                var aiQuota = quotaService.getAiWritingQuota(user, p.getNo());
                canGrade = aiQuota.canGrade();
                if (!canGrade) {
                    if (!user.isVip() && p.getNo() > 52) {
                        s.setOverallFeedback("Luyện viết và chấm AI câu " + p.getNo() + " yêu cầu gói VIP.");
                    } else {
                        s.setOverallFeedback("Bạn đã sử dụng hết hạn mức " + (user.isVip() ? 20 : 2) + " lượt AI chấm hôm nay.");
                    }
                }
            }
            if (canGrade) {
                try {
                    if (aiGradingService != null) {
                        aiGradingService.gradeSubmission(s, p);
                        if (quotaService != null) quotaService.consumeAiWritingQuota(user);
                    }
                } catch (Exception ignored) {}
            }
        }
        WritingSubmission entityToSave = new WritingSubmission();
        if (attemptId != null) {
            WritingSubmissionDTO thisAttemptSub = examSubmissions(user.getId(), attemptId).get(promptId);
            if (thisAttemptSub != null) {
                Long key = submissionKey(thisAttemptSub.getId());
                if (key != null) {
                    entityToSave = submissions.findById(key).orElse(new WritingSubmission());
                }
            }
        }
        save(entityToSave, s);
        if (coinService != null && hasContent && user.getId() != null && attemptId == null) {
            coinService.earnWritingDailyReward(user.getId());
            coinService.earnDailyActiveReward(user.getId());
        }
        return s;
    }
    public WritingSubmissionDTO regradeWithAi(String id, Long userId) {
        WritingSubmission e = locked(id);
        WritingSubmissionDTO s = decode(e);
        if (!Objects.equals(e.getLearnerId(), userId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        WritingPrompt p = prompts.findById(s.getPromptId()).orElse(null);
        if (aiGradingService != null) {
            aiGradingService.gradeSubmission(s, p);
        }
        save(e, s);
        return s;
    }
    /** Chỉ đổi trạng thái, tuyệt đối không nhận lại nội dung bài sau khi người học đã xem đáp án. */
    public void sendToTeacher(String id, UserDTO user) {
        if (!user.isVip()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (quotaService != null) {
            var teacherQuota = quotaService.getTeacherReviewQuota(user);
            if (!teacherQuota.canSubmit()) throw new IllegalArgumentException(teacherQuota.message());
        }
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e);
        if (!Objects.equals(e.getLearnerId(), user.getId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!"submitted".equals(s.getStatus())) throw new IllegalArgumentException("Bài đã được gửi chấm.");
        // Bị GV từ chối thì phải làm lại (tạo bài mới) mới được gửi; không gửi lại chính bản đã bị từ chối.
        if (isRejectedExamSubmission(s) || (s.getRejectReason() != null && !s.getRejectReason().isBlank()))
            throw new IllegalArgumentException("Giáo viên đã từ chối chấm bài này. Hãy làm lại để gửi lại Giáo viên chấm.");
        if (!hasAnswer(s.getQuestionNo(), s.getStudentAnswer()))
            throw new IllegalArgumentException("Bài chưa có nội dung nên không thể gửi Giáo viên chấm.");
        s.setStatus("waiting"); s.setDueDeadline("Đang chờ Giáo viên nhận chấm"); s.setRejectReason(null); save(e,s);
    }
    public static boolean hasAnswer(int no, String answer) {
        String content = Objects.toString(answer, "");
        if (no <= 52) content = content.replace("㉠", "").replace("㉡", "");
        return !content.isBlank();
    }

    /**
     * Đếm số ký tự thực tế của học viên viết.
     * Với câu 51, 52: tách theo từng dòng và loại bỏ tiền tố định dạng "㉠", "㉡" để đếm chính xác số ký tự học viên nhập cho từng ô.
     */
    public static int countActualCharacters(int no, String answer) {
        if (answer == null || answer.isBlank()) return 0;
        if (no <= 52) {
            int count = 0;
            for (String line : answer.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("㉠")) {
                    trimmed = trimmed.substring(1).trim();
                } else if (trimmed.startsWith("㉡")) {
                    trimmed = trimmed.substring(1).trim();
                }
                count += trimmed.length();
            }
            return count;
        }
        return answer.trim().length();
    }
    public boolean claimSubmission(String id, UserDTO teacher) {
        requireTeacher(teacher);
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e);
        if (!("waiting".equals(s.getStatus()) || "appeal".equals(s.getStatus()))) return false;
        if ("appeal".equals(s.getStatus()) && !Objects.equals(e.getMentorId(), teacher.getId())) return false;
        s.setStatus("claimed"); s.setMentorId(teacher.getId()); s.setMentorName(teacher.getFullName());
        s.setDueDeadline("Đang chấm"); save(e,s); return true;
    }
    public boolean rejectSubmission(String id, UserDTO teacher, String reason) {
        requireTeacher(teacher);
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e);
        if (!"waiting".equalsIgnoreCase(s.getStatus())) return false;
        String rejectMsg = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Giao vien tu choi yeu cau cham bai.";
        s.setStatus("submitted"); s.setMentorId(null); s.setMentorName(null);
        s.setDueDeadline("Giao vien tu choi cham bai"); s.setRejectReason(rejectMsg); save(e, s);
        notify(s, "Yeu cau cham bai bi tu choi", "Giao vien tu choi cham bai cua ban. Ly do: " + rejectMsg);
        return true;
    }
    public boolean gradeSubmission(String id, UserDTO teacher, Map<String,Integer> criteria, Integer total,
                                   String feedback, String model, String decision, String message) {
        requireTeacher(teacher);
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e);
        if (!Objects.equals(e.getMentorId(), teacher.getId()) || !("claimed".equals(s.getStatus()) || "appeal".equals(s.getStatus()))) return false;
        boolean appeal = s.isAppealUsed() && !s.isAppealResolved();
        if (appeal && !Set.of("revise", "uphold").contains(Objects.toString(decision, "")))
            throw new IllegalArgumentException("Chọn sửa kết quả hoặc giữ nguyên kết quả khiếu nại.");
        if (message != null && message.length() > 2000) throw new IllegalArgumentException("Lời nhắn tối đa 2000 ký tự.");
        if (appeal && "uphold".equals(decision)) {
            if (message == null || message.isBlank()) throw new IllegalArgumentException("Vui lòng giải thích lý do giữ nguyên kết quả.");
        } else {
            if (feedback == null || feedback.isBlank() || feedback.length() > 6000) throw new IllegalArgumentException("Nhận xét bắt buộc, tối đa 6000 ký tự.");
            int score = 0;
            if (s.getQuestionNo() >= 53) {
                if (total == null || total < 0 || total > s.getMaxScore()) throw new IllegalArgumentException("Điểm phải từ 0 đến " + s.getMaxScore() + ".");
                score = total;
            } else {
                for (CriterionScore c : s.getCriteriaScores()) {
                    Integer value = criteria.get(c.getName());
                    if (value == null || value < 0 || value > c.getMax()) throw new IllegalArgumentException("Điểm mỗi chỗ trống phải từ 0 đến " + c.getMax());
                    c.setScore(value); score += value;
                }
            }
            s.setTotalScore(score); s.setOverallFeedback(feedback.trim());
            if (model != null && !model.isBlank()) s.setModelAnswer(model.trim());
            s.setGradedAt(LocalDateTime.now().format(FMT));
        }
        if (appeal) {
            s.setAppealResolved(true);
            s.setAppealDecision(decision);
            s.setAppealMessage(message);
            s.setAppealResolvedAt(LocalDateTime.now().format(FMT));
            s.setGradedAt(LocalDateTime.now().format(FMT));
        }
        s.setStatus("graded"); s.setDueDeadline("Đã chấm"); save(e,s);
        notify(s, appeal ? "Đã xử lý khiếu nại điểm bài Viết" : "Giáo viên đã chấm bài Viết", appeal
            ? "Kết quả: " + s.getOriginalScore() + " → " + s.getTotalScore() + "/" + s.getMaxScore() + ". Xem nhận xét và lời nhắn của Giáo viên."
            : "Bài viết câu " + s.getQuestionNo() + ": " + s.getTotalScore() + "/" + s.getMaxScore() + ".");
        return true;
    }

    /** Lưu tạm điểm và nhận xét đang chấm dở của Giáo viên; giữ nguyên trạng thái claimed/appeal, không gửi thông báo cho học viên. */
    public boolean saveGradingDraft(String id, UserDTO teacher, Map<String, Integer> criteria, Integer total,
                                    String feedback, String model, String decision, String message) {
        requireTeacher(teacher);
        WritingSubmission e = locked(id);
        WritingSubmissionDTO s = decode(e);
        if (!Objects.equals(e.getMentorId(), teacher.getId()) || !("claimed".equals(s.getStatus()) || "appeal".equals(s.getStatus()))) {
            return false;
        }
        if (feedback != null && feedback.length() > 6000) {
            throw new IllegalArgumentException("Nhận xét tối đa 6000 ký tự.");
        }
        if (message != null && message.length() > 2000) {
            throw new IllegalArgumentException("Lời nhắn tối đa 2000 ký tự.");
        }
        if (s.getQuestionNo() >= 53) {
            if (total != null) {
                if (total < 0 || total > s.getMaxScore()) {
                    throw new IllegalArgumentException("Điểm phải từ 0 đến " + s.getMaxScore() + ".");
                }
                s.setTotalScore(total);
            } else {
                s.setTotalScore(null);
            }
        } else {
            int score = 0;
            boolean hasAnyCriterion = false;
            for (CriterionScore c : s.getCriteriaScores()) {
                Integer value = criteria != null ? criteria.get(c.getName()) : null;
                if (value != null) {
                    if (value < 0 || value > c.getMax()) {
                        throw new IllegalArgumentException("Điểm mỗi chỗ trống phải từ 0 đến " + c.getMax());
                    }
                    c.setScore(value);
                    score += value;
                    hasAnyCriterion = true;
                } else {
                    c.setScore(0);
                }
            }
            s.setTotalScore(hasAnyCriterion ? score : null);
        }
        s.setOverallFeedback(feedback != null && !feedback.isBlank() ? feedback.trim() : null);
        s.setModelAnswer(model != null && !model.isBlank() ? model.trim() : null);
        if (s.isAppealUsed() && !s.isAppealResolved()) {
            if (decision != null && Set.of("revise", "uphold").contains(decision)) {
                s.setAppealDecision(decision);
            }
            s.setAppealMessage(message != null && !message.isBlank() ? message.trim() : null);
        }
        save(e, s);
        return true;
    }
    public boolean appealSubmission(String id, Long learnerId, String reason) {
        WritingSubmission e = locked(id); WritingSubmissionDTO s = decode(e);
        if (!Objects.equals(e.getLearnerId(), learnerId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!"graded".equals(s.getStatus()) || s.isAppealUsed()) return false;
        if (reason == null || reason.trim().length() < 10 || reason.length() > 2000) throw new IllegalArgumentException("Lý do cần từ 10 đến 2000 ký tự.");
        s.setAppealUsed(true); s.setOriginalScore(s.getTotalScore()); s.setOriginalFeedback(s.getOverallFeedback());
        s.setOriginalModelAnswer(s.getModelAnswer()); s.setOriginalGradedAt(s.getGradedAt());
        s.setAppealedAt(LocalDateTime.now().format(FMT));
        s.setAppealReason(reason.trim()); s.setStatus("appeal"); save(e,s); return true;
    }
    public boolean askQuestion(String id, Long userId, String question) {
        WritingSubmission e=locked(id); WritingSubmissionDTO s=decode(e);
        if (!Objects.equals(e.getLearnerId(),userId) || s.getTotalScore()==null) return false;
        if(question==null || question.trim().length()<5 || question.length()>2000) return false;
        s.setStudentQuestion(question.trim());save(e,s);return true;
    }
    /** Xoá bỏ nháp của user cho câu này (ví dụ khi đã nộp bài). */
    @Transactional
    public void deleteDraft(Long userId, int questionNo) {
        deleteDraft(userId, questionNo, null);
    }

    @Transactional
    public void deleteDraft(Long userId, int questionNo, Long promptId) {
        if (userId == null) return;
        List<WritingSubmission> drafts = submissions.findByLearnerId(userId).stream()
                .filter(e -> {
                    try {
                        WritingSubmissionDTO s = json.readValue(e.getPayload(), WritingSubmissionDTO.class);
                        boolean match = "draft".equalsIgnoreCase(s.getStatus()) && s.getQuestionNo() == questionNo;
                        if (match && promptId != null) {
                            match = Objects.equals(s.getPromptId(), promptId);
                        }
                        return match;
                    } catch (Exception ex) { return false; }
                }).toList();
        if (!drafts.isEmpty()) {
            submissions.deleteAll(drafts);
            try { submissions.flush(); } catch (Exception ignored) {}
        }
    }

    /** Luu nhap bai viet (dang lam do). Moi user+prompt chi giu 1 nhap moi nhat. */
    @Transactional
    public WritingSubmissionDTO saveDraft(UserDTO user, Long promptId, String answer) {
        return saveDraft(user, promptId, answer, 0);
    }

    @Transactional
    public WritingSubmissionDTO saveDraft(UserDTO user, Long promptId, String answer, int durationSeconds) {
        if (user == null || user.getId() == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        WritingPrompt p = prompts.findById(promptId).filter(w -> w.getStatus() == QuestionStatus.ACTIVE)
                .orElseThrow(() -> new IllegalArgumentException("De viet khong con kha dung."));

        String cleanAnswer = Objects.toString(answer, "").trim();
        // Không lưu nháp nếu bài hoàn toàn trống hoặc câu 51/52 chưa có ký tự trả lời
        if (cleanAnswer.isEmpty() || (p.getNo() <= 52 && !hasAnswer(p.getNo(), cleanAnswer))) {
            return null;
        }

        // Tránh beacon gửi sau khi submit: nếu nội dung trùng với bài đã nộp của prompt này thì bỏ qua
        String normalizedClean = normalizeAnswer(cleanAnswer);
        boolean alreadySubmitted = submissions.findByLearnerId(user.getId()).stream()
                .filter(e -> Objects.equals(e.getPromptId(), promptId))
                .map(this::decodeSafe)
                .filter(Objects::nonNull)
                .filter(s -> !"draft".equalsIgnoreCase(s.getStatus()))
                .anyMatch(s -> normalizedClean.equals(normalizeAnswer(s.getStudentAnswer())));
        if (alreadySubmitted) {
            return null;
        }

        Optional<WritingSubmission> existing = submissions.findByLearnerId(user.getId()).stream()
                .filter(e -> Objects.equals(e.getPromptId(), promptId))
                .filter(e -> {
                    try { return "draft".equalsIgnoreCase(json.readValue(e.getPayload(), WritingSubmissionDTO.class).getStatus()); }
                    catch (Exception ex) { return false; }
                }).findFirst();
        WritingSubmission entity = existing.orElse(new WritingSubmission());
        WritingSubmissionDTO s;
        if (existing.isPresent()) {
            s = decode(entity);
        } else {
            s = new WritingSubmissionDTO();
            s.setLearnerId(user.getId()); s.setLearnerName(user.getFullName()); s.setLearnerEmail(user.getEmail());
            s.setPromptId(p.getId()); s.setQuestionNo(p.getNo()); s.setPrompt(p.getPromptKo());
            s.setMaxScore(p.getNo() == 54 ? 50 : p.getNo() == 53 ? 30 : 10);
            s.setTitle("Nhap · Viet cau " + p.getNo()); s.setSource("Luyen tap");
        }
        s.setStudentAnswer(cleanAnswer);
        s.setWordCount(countActualCharacters(p.getNo(), cleanAnswer));
        s.setStatus("draft");
        s.setSubmittedAt(LocalDateTime.now().format(FMT));
        s.setDueDeadline("Đang làm dở");
        if (durationSeconds > 0) {
            s.setDurationSeconds(durationSeconds);
        }
        save(entity, s);
        return s;
    }

    /** Lay nhap moi nhat cua user cho cau nay (null neu khong co). Tu dong don dep neu draft trung voi bai da nop. */
    @Transactional
    public WritingSubmissionDTO getDraft(Long userId, int questionNo) {
        return getDraft(userId, questionNo, null);
    }

    @Transactional
    public WritingSubmissionDTO getDraft(Long userId, int questionNo, Long promptId) {
        if (userId == null) return null;
        List<WritingSubmission> userSubs = submissions.findByLearnerId(userId);
        Optional<WritingSubmission> draftOpt = userSubs.stream()
                .filter(e -> {
                    try {
                        WritingSubmissionDTO s = json.readValue(e.getPayload(), WritingSubmissionDTO.class);
                        boolean match = "draft".equalsIgnoreCase(s.getStatus()) && s.getQuestionNo() == questionNo;
                        if (match && promptId != null) {
                            match = Objects.equals(s.getPromptId(), promptId);
                        }
                        return match;
                    } catch (Exception ex) { return false; }
                })
                .max(Comparator.comparingLong(WritingSubmission::getId));

        if (draftOpt.isEmpty()) return null;

        WritingSubmission draftEntity = draftOpt.get();
        WritingSubmissionDTO draft = decode(draftEntity);
        String draftAns = normalizeAnswer(draft.getStudentAnswer());

        if (draftAns.isEmpty()) {
            submissions.delete(draftEntity);
            try { submissions.flush(); } catch (Exception ignored) {}
            return null;
        }

        // Nếu nội dung bản nháp trùng khớp với một bài đã nộp trước đó thì đây là tàn dư cũ -> dọn dẹp và trả về null
        Long targetPromptId = promptId != null ? promptId : draft.getPromptId();
        boolean matchesSubmitted = userSubs.stream()
                .map(this::decodeSafe)
                .filter(Objects::nonNull)
                .filter(s -> !"draft".equalsIgnoreCase(s.getStatus())
                        && s.getQuestionNo() == questionNo
                        && (targetPromptId == null || Objects.equals(s.getPromptId(), targetPromptId)))
                .anyMatch(s -> draftAns.equals(normalizeAnswer(s.getStudentAnswer())));

        if (matchesSubmitted) {
            submissions.delete(draftEntity);
            try { submissions.flush(); } catch (Exception ignored) {}
            return null;
        }

        return draft;
    }


    private WritingSubmissionDTO decodeSafe(WritingSubmission e) {
        try {
            return json.readValue(e.getPayload(), WritingSubmissionDTO.class);
        } catch (Exception ex) {
            return null;
        }
    }
    public boolean rateSubmission(String id, Long userId, int rating) {
        WritingSubmission e=locked(id); WritingSubmissionDTO s=decode(e);
        if(!Objects.equals(e.getLearnerId(),userId) || s.getTotalScore()==null || rating<1 || rating>5) return false;
        s.setRating(rating);save(e,s);return true;
    }
    public boolean replyQuestion(String id, UserDTO teacher, String reply) {
        requireTeacher(teacher);WritingSubmission e=locked(id);WritingSubmissionDTO s=decode(e);
        if(!Objects.equals(e.getMentorId(),teacher.getId()) || reply==null || reply.isBlank() || reply.length()>2000) return false;
        s.setTeacherReply(reply.trim());save(e,s);return true;
    }
    private void requireTeacher(UserDTO t) {
        if(t==null || (!t.isMentor() && !t.isAdmin())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private static Long submissionKey(String id) {
        try { return id == null ? null : Long.valueOf(id); }
        catch (NumberFormatException ex) { return null; }
    }
    private WritingSubmission locked(String id) {
        Long key = submissionKey(id);
        if (key == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return submissions.findForUpdate(key).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    private WritingSubmissionDTO decode(WritingSubmission e) {
        try { return json.readValue(e.getPayload(), WritingSubmissionDTO.class); }
        catch(Exception ex) { throw new IllegalStateException("Không đọc được bài viết đã lưu.",ex); }
    }
    private void save(WritingSubmission e, WritingSubmissionDTO s) {
        e.setUserId(s.getLearnerId()); e.setLearnerId(s.getLearnerId()); e.setPromptId(s.getPromptId());
        e.setMode(s.getExamAttemptId() == null ? "PRACTICE" : "EXAM");
        e.setMentorId(s.getMentorId());
        // CHECK của bảng SQL Server dùng các trạng thái này; payload giữ trạng thái chi tiết cho UI và khiếu nại.
        e.setStatus(switch (s.getStatus()) {
            case "draft" -> "DRAFT";
            case "submitted" -> "DRAFT";
            case "waiting", "appeal" -> "WAITING_MENTOR";
            case "claimed" -> "GRADING";
            case "graded" -> "GRADED";
            default -> throw new IllegalStateException("Trạng thái bài viết không hợp lệ: " + s.getStatus());
        });
        try { e.setPayload(json.writeValueAsString(s)); } catch(Exception ex) { throw new IllegalStateException(ex); }
        e = submissions.save(e);
        s.setId(e.getId().toString());
        s.setChartImage(s.getChartFilename() == null || s.getSourceId() == null ? null : "/writing/submission/" + s.getId() + "/chart");
        try { e.setPayload(json.writeValueAsString(s)); } catch(Exception ex) { throw new IllegalStateException(ex); }
    }
    private void notify(WritingSubmissionDTO s,String title,String message) {
        UserNotification n=new UserNotification(); n.setUserId(s.getLearnerId());n.setTitle(title);n.setMessage(message);
        n.setType("WRITING_GRADED");n.setLink("/writing/feedback?id="+s.getId());notifications.save(n);
    }
}

