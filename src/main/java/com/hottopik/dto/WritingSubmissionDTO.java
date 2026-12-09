package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá
import java.time.LocalDateTime; // ngày giờ
import java.time.format.DateTimeFormatter; // định dạng ngày giờ
import java.util.*; // các class trong gói java.util

// ===== WritingSubmissionDTO: BÀI VIẾT (CHẤM AI / GIÁO VIÊN) =====
// Dùng ở AiGradingService, WritingSubmissionService, LearnerExamService, PracticeService, TeacherPortalController, ExamScoreCalculator
public class WritingSubmissionDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private String id; // id (khoá chính)
    private String title; // tiêu đề
    private String source; // nguồn
    private String learnerName; // tên học viên
    private String learnerEmail; // email học viên
    private int questionNo; // số câu hỏi
    private String status; // "waiting", "claimed", "graded", "appeal"
    private String mentorName; // tên giáo viên
    private String prompt; // đề bài
    private boolean hasChart; // có biểu đồ (câu 53)
    private List<ChartItem> chartItems = new ArrayList<>(); // dữ liệu biểu đồ
    private String studentAnswer; // đáp án học viên
    private int wordCount; // số lượng từ
    private String submittedAt; // thời điểm nộp
    private String dueDeadline; // hạn chấm
    private String gradedAt; // lúc chấm
    private Integer aiScore; // điểm AI
    private int maxScore; // điểm tối đa
    private Integer totalScore; // tổng điểm
    private List<CriterionScore> criteriaScores = new ArrayList<>(); // điểm theo tiêu chí
    private String overallFeedback; // nhận xét chung
    private String aiFeedback; // nhận xét AI
    public String getAiFeedback() { return aiFeedback; } // getter aiFeedback
    public void setAiFeedback(String aiFeedback) { this.aiFeedback = aiFeedback; } // setter aiFeedback
    private String modelAnswer; // Optional
    private List<CorrectionAnnotation> annotations = new ArrayList<>(); // chú thích sửa lỗi trên bài
    private String studentQuestion; // câu hỏi học viên
    private String teacherReply; // phản hồi của giáo viên
    private Integer rating; // số sao
    private String appealReason; // lý do khiếu nại
    private String rejectReason; // lý do từ chối

    private Long learnerId; // id học viên
    public Long getLearnerId() { return learnerId; } // getter learnerId
    public void setLearnerId(Long value) { this.learnerId = value; } // setter learnerId
    private Long mentorId; // id giáo viên
    public Long getMentorId() { return mentorId; } // getter mentorId
    public void setMentorId(Long value) { this.mentorId = value; } // setter mentorId
    private Long promptId; // id đề bài
    private Long examAttemptId; // id lượt làm đề thi
    public Long getExamAttemptId() { return examAttemptId; } // getter examAttemptId
    public void setExamAttemptId(Long value) { examAttemptId = value; } // setter id lượt thi
    public Long getPromptId() { return promptId; } // getter promptId
    public void setPromptId(Long value) { this.promptId = value; } // setter promptId
    private boolean appealUsed; // đã dùng quyền khiếu nại
    public boolean isAppealUsed() { return appealUsed; } // getter appealUsed
    public void setAppealUsed(boolean value) { this.appealUsed = value; } // setter appealUsed
    private boolean appealResolved; // khiếu nại đã xử lý
    public boolean isAppealResolved() { return appealResolved; } // getter appealResolved
    public void setAppealResolved(boolean value) { this.appealResolved = value; } // setter appealResolved
    private Integer originalScore; // điểm gốc
    public Integer getOriginalScore() { return originalScore; } // getter originalScore
    public void setOriginalScore(Integer value) { this.originalScore = value; } // setter originalScore
    private String originalFeedback; // nhận xét gốc
    public String getOriginalFeedback() { return originalFeedback; } // getter originalFeedback
    public void setOriginalFeedback(String value) { this.originalFeedback = value; } // setter originalFeedback
    private String originalModelAnswer; // bài mẫu gốc
    public String getOriginalModelAnswer() { return originalModelAnswer; } // getter originalModelAnswer
    public void setOriginalModelAnswer(String value) { this.originalModelAnswer = value; } // setter originalModelAnswer
    private String originalGradedAt; // lúc chấm gốc
    public String getOriginalGradedAt() { return originalGradedAt; } // getter originalGradedAt
    public void setOriginalGradedAt(String value) { this.originalGradedAt = value; } // setter originalGradedAt
    private String appealedAt; // lúc khiếu nại
    public String getAppealedAt() { return appealedAt; } // getter appealedAt
    public void setAppealedAt(String value) { this.appealedAt = value; } // setter appealedAt
    private String appealResolvedAt; // lúc xử lý khiếu nại
    public String getAppealResolvedAt() { return appealResolvedAt; } // getter appealResolvedAt
    public void setAppealResolvedAt(String value) { this.appealResolvedAt = value; } // setter appealResolvedAt
    private String appealMessage; // nội dung khiếu nại
    public String getAppealMessage() { return appealMessage; } // getter appealMessage
    public void setAppealMessage(String value) { this.appealMessage = value; } // setter appealMessage
    private String appealDecision; // quyết định khiếu nại
    public String getAppealDecision() { return appealDecision; } // getter appealDecision
    public void setAppealDecision(String value) { this.appealDecision = value; } // setter appealDecision
    private Long sourceId; // id nguồn
    public Long getSourceId() { return sourceId; } // getter sourceId
    public void setSourceId(Long value) { sourceId = value; } // setter id nguồn đề
    private String chartFilename; // tên file ảnh biểu đồ
    public String getChartFilename() { return chartFilename; } // getter chartFilename
    public void setChartFilename(String value) { chartFilename = value; } // setter tên file biểu đồ
    private String chartImage; // URL ảnh biểu đồ
    public String getChartImage() { return chartImage; } // getter chartImage
    public void setChartImage(String value) { this.chartImage = value; } // setter chartImage

    private Integer durationSeconds; // thời gian làm bài (giây)
    public Integer getDurationSeconds() { return durationSeconds; } // getter durationSeconds
    public void setDurationSeconds(Integer durationSeconds) { this.durationSeconds = durationSeconds; } // setter durationSeconds

    public WritingSubmissionDTO() { // constructor rỗng (JPA / Spring cần)
    }

    // ===== ChartItem: 1 CỘT BIỂU ĐỒ =====
    public static class ChartItem implements Serializable { // class con
        private String label; // nhãn
        private double value; // giá trị
        private String width; // độ rộng (CSS)

        public ChartItem() {} // constructor rỗng (JPA / Spring cần)
        public ChartItem(String label, double value, String width) { // constructor
            this.label = label; // gán label
            this.value = value; // gán value
            this.width = width; // gán width
        }
        public String getLabel() { return label; } // getter label
        public void setLabel(String label) { this.label = label; } // setter label
        public double getValue() { return value; } // getter value
        public void setValue(double value) { this.value = value; } // setter value
        public String getWidth() { return width; } // getter width
        public void setWidth(String width) { this.width = width; } // setter width
    }

    // ===== CriterionScore: ĐIỂM 1 TIÊU CHÍ =====
    public static class CriterionScore implements Serializable { // class con
        private String name; // tên
        private int score; // điểm
        private int max; // tối đa

        public CriterionScore() {} // constructor rỗng (JPA / Spring cần)
        public CriterionScore(String name, int score, int max) { // constructor
            this.name = name; // gán name
            this.score = score; // gán score
            this.max = max; // gán max
        }
        public String getName() { return name; } // getter name
        public void setName(String name) { this.name = name; } // setter name
        public int getScore() { return score; } // getter score
        public void setScore(int score) { this.score = score; } // setter score
        public int getMax() { return max; } // getter max
        public void setMax(int max) { this.max = max; } // setter max
    }

    // ===== CorrectionAnnotation: 1 CHÚ THÍCH SỬA LỖI =====
    public static class CorrectionAnnotation implements Serializable { // class con
        private String phrase; // cụm từ sai
        private String kind; // "grammar", "vocab", "spelling", "style"
        private String kindLabel; // nhãn loại lỗi
        private String fix; // cách sửa
        private String note; // ghi chú
        private String color; // màu đánh dấu

        public CorrectionAnnotation() {} // constructor rỗng (JPA / Spring cần)
        public CorrectionAnnotation(String phrase, String kind, String kindLabel, String fix, String note, String color) { // constructor
            this.phrase = phrase; // gán phrase
            this.kind = kind; // gán kind
            this.kindLabel = kindLabel; // gán kindLabel
            this.fix = fix; // gán fix
            this.note = note; // gán note
            this.color = color; // gán color
        }
        public String getPhrase() { return phrase; } // getter phrase
        public void setPhrase(String phrase) { this.phrase = phrase; } // setter phrase
        public String getKind() { return kind; } // getter kind
        public void setKind(String kind) { this.kind = kind; } // setter kind
        public String getKindLabel() { return kindLabel; } // getter kindLabel
        public void setKindLabel(String kindLabel) { this.kindLabel = kindLabel; } // setter kindLabel
        public String getFix() { return fix; } // getter fix
        public void setFix(String fix) { this.fix = fix; } // setter fix
        public String getNote() { return note; } // getter note
        public void setNote(String note) { this.note = note; } // setter note
        public String getColor() { return color; } // getter color
        public void setColor(String color) { this.color = color; } // setter color
    }

    // Getters and Setters
    public String getId() { return id; } // getter id
    public void setId(String id) { this.id = id; } // setter id
    public String getTitle() { return title; } // getter title
    public void setTitle(String title) { this.title = title; } // setter title
    public String getSource() { return source; } // getter source
    public void setSource(String source) { this.source = source; } // setter source
    public String getLearnerName() { return learnerName; } // getter learnerName
    public void setLearnerName(String learnerName) { this.learnerName = learnerName; } // setter learnerName
    public String getLearnerEmail() { return learnerEmail; } // getter learnerEmail
    public void setLearnerEmail(String learnerEmail) { this.learnerEmail = learnerEmail; } // setter learnerEmail
    public int getQuestionNo() { return questionNo; } // getter questionNo
    public void setQuestionNo(int questionNo) { this.questionNo = questionNo; } // setter questionNo
    public String getStatus() { return status; } // getter status
    public void setStatus(String status) { this.status = status; } // setter status
    public String getMentorName() { return mentorName; } // getter mentorName
    public void setMentorName(String mentorName) { this.mentorName = mentorName; } // setter mentorName
    public String getPrompt() { return prompt; } // getter prompt
    public void setPrompt(String prompt) { this.prompt = prompt; } // setter prompt
    public boolean isHasChart() { return hasChart; } // getter hasChart
    public void setHasChart(boolean hasChart) { this.hasChart = hasChart; } // setter hasChart
    public List<ChartItem> getChartItems() { return chartItems; } // getter chartItems
    public void setChartItems(List<ChartItem> chartItems) { this.chartItems = chartItems; } // setter chartItems
    public String getStudentAnswer() { return studentAnswer; } // getter studentAnswer
    public void setStudentAnswer(String studentAnswer) { this.studentAnswer = studentAnswer; } // setter studentAnswer
    public int getWordCount() { return wordCount; } // getter wordCount
    public void setWordCount(int wordCount) { this.wordCount = wordCount; } // setter wordCount
    public String getSubmittedAt() { return submittedAt; } // getter submittedAt
    public void setSubmittedAt(String submittedAt) { this.submittedAt = submittedAt; } // setter submittedAt
    public String getDueDeadline() { return dueDeadline; } // getter dueDeadline
    public void setDueDeadline(String dueDeadline) { this.dueDeadline = dueDeadline; } // setter dueDeadline
    public String getGradedAt() { return gradedAt; } // getter gradedAt
    public void setGradedAt(String gradedAt) { this.gradedAt = gradedAt; } // setter gradedAt
    public Integer getAiScore() { return aiScore; } // getter aiScore
    public void setAiScore(Integer aiScore) { this.aiScore = aiScore; } // setter aiScore
    public int getMaxScore() { return maxScore; } // getter maxScore
    public void setMaxScore(int maxScore) { this.maxScore = maxScore; } // setter maxScore
    public Integer getTotalScore() { return totalScore; } // getter totalScore
    public void setTotalScore(Integer totalScore) { this.totalScore = totalScore; } // setter totalScore
    @com.fasterxml.jackson.annotation.JsonIgnore // không xuất ra JSON
    public Integer getFinalScore() { return totalScore != null ? totalScore : aiScore; } // getter finalScore
    public List<CriterionScore> getCriteriaScores() { return criteriaScores; } // getter criteriaScores
    public void setCriteriaScores(List<CriterionScore> criteriaScores) { this.criteriaScores = criteriaScores; } // setter criteriaScores
    public String getOverallFeedback() { return overallFeedback; } // getter overallFeedback
    public void setOverallFeedback(String overallFeedback) { this.overallFeedback = overallFeedback; } // setter overallFeedback
    public String getModelAnswer() { return modelAnswer; } // getter modelAnswer
    public void setModelAnswer(String modelAnswer) { this.modelAnswer = modelAnswer; } // setter modelAnswer
    public List<CorrectionAnnotation> getAnnotations() { return annotations; } // getter annotations
    public void setAnnotations(List<CorrectionAnnotation> annotations) { this.annotations = annotations; } // setter annotations
    public String getStudentQuestion() { return studentQuestion; } // getter studentQuestion
    public void setStudentQuestion(String studentQuestion) { this.studentQuestion = studentQuestion; } // setter studentQuestion
    public String getTeacherReply() { return teacherReply; } // getter teacherReply
    public void setTeacherReply(String teacherReply) { this.teacherReply = teacherReply; } // setter teacherReply
    public Integer getRating() { return rating; } // getter rating
    public void setRating(Integer rating) { this.rating = rating; } // setter rating
    public String getAppealReason() { return appealReason; } // getter appealReason
    public void setAppealReason(String appealReason) { this.appealReason = appealReason; } // setter appealReason
    public String getRejectReason() { return rejectReason; } // getter rejectReason
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; } // setter rejectReason
}
