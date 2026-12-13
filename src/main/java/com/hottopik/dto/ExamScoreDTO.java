package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá
import java.util.Locale; // vùng ngôn ngữ

// DTO chứa điểm số chuẩn của Đề thi (Full Mock & Mini Test)
// - Nghe TOPIK I: 30 câu / 100đ -> 3.33 điểm/câu
// - Đọc TOPIK I: 40 câu / 100đ -> 2.50 điểm/câu
// - TOPIK II: Đọc & Nghe đều 50 câu / 100đ -> 2.0 điểm/câu
// - Viết TOPIK II: Câu 51 (10đ), 52 (10đ), 53 (30đ), 54 (50đ) -> 100đ
// ===== ExamScoreDTO: KẾT QUẢ ĐIỂM 1 LƯỢT THI THỬ =====
// Tính ở ExamScoreCalculator; hiển thị ở LearnerExamController; ProgressService dùng HistoryItem
public class ExamScoreDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private double totalEarnedScore; // tổng điểm đạt
    private double totalMaxScore; // điểm tối đa tổng
    private int totalCorrect; // đúng tổng
    private int totalQuestions; // câu hỏi tổng

    // Nghe
    private boolean hasListening; // đề có phần Nghe
    private int listenCorrect; // đúng nghe
    private int listenTotal; // tổng nghe
    private double listenScore; // điểm nghe
    private double listenMaxScore; // điểm tối đa nghe
    private double listenPointPerQuestion; // điểm mỗi câu Nghe

    // Đọc
    private boolean hasReading; // đề có phần Đọc
    private int readCorrect; // đúng đã đọc
    private int readTotal; // tổng đã đọc
    private double readScore; // điểm đã đọc
    private double readMaxScore; // điểm tối đa đã đọc
    private double readPointPerQuestion; // điểm mỗi câu Đọc

    // Viết
    private boolean hasWriting; // đề có phần Viết
    private Double writingTotalScore; // null nếu chưa có điểm nào
    private double writingMaxScore; // điểm tối đa bài viết
    private Double writing51Score; // điểm câu 51
    private Double writing52Score; // điểm câu 52
    private Double writing53Score; // điểm câu 53
    private Double writing54Score; // điểm câu 54
    private String writingStatus; // "GRADED", "PARTIAL", "WAITING", "NOT_SUBMITTED"
    private String writing51Status; // "GRADED", "AUTO", "WAITING", "NOT_SUBMITTED", "EMPTY"
    private String writing52Status; // trạng thái chấm câu 52
    private String writing53Status; // trạng thái chấm câu 53
    private String writing54Status; // trạng thái chấm câu 54
    private String writing51Feedback; // nhận xét câu 51
    private String writing52Feedback; // nhận xét câu 52
    private String writing53Feedback; // nhận xét câu 53
    private String writing54Feedback; // nhận xét câu 54

    // Đánh giá
    private String gradeBadge; // "Xuất sắc", "Rất tốt", "Đạt", "Cần cố gắng"
    private String gradeCss;   // "success", "info", "warning", "danger"

    public ExamScoreDTO() { // constructor rỗng (JPA / Spring cần)
    }

    // ===== ĐỊNH DẠNG ĐIỂM (BỎ SỐ 0 THỪA) =====
    public static String formatScore(double val) { // val = điểm
        if (Math.abs(val - Math.round(val)) < 0.001) { // là số nguyên
            return String.valueOf((long) Math.round(val)); // in không có phần thập phân
        }
        return String.format(Locale.US, "%.2f", val).replaceAll("\\.?0+$", ""); // tối đa 2 chữ số, bỏ 0 cuối
    }

    public String getFormattedTotalScore() { // getter formattedTotalScore
        return formatScore(totalEarnedScore); // tổng điểm đạt → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedMaxScore() { // getter formattedMaxScore
        return formatScore(totalMaxScore); // tổng điểm tối đa → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedListenScore() { // getter formattedListenScore
        return formatScore(listenScore); // điểm Nghe → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedListenMaxScore() { // getter formattedListenMaxScore
        return formatScore(listenMaxScore); // điểm Nghe tối đa → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedReadScore() { // getter formattedReadScore
        return formatScore(readScore); // điểm Đọc → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedReadMaxScore() { // getter formattedReadMaxScore
        return formatScore(readMaxScore); // điểm Đọc tối đa → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedWritingScore() { // getter formattedWritingScore
        return writingTotalScore != null ? formatScore(writingTotalScore) : "0"; // điểm Viết (null -> "0") → ExamScoreDTO.formatScore() dòng 63
    }

    public String getFormattedWriting51Score() { // getter formattedWriting51Score
        if (writing51Score != null) return formatScore(writing51Score); // có điểm câu 51 → ExamScoreDTO.formatScore() dòng 63
        if ("WAITING".equals(writing51Status)) return "Chờ chấm"; // đang chờ chấm
        return "—"; // chưa có
    }

    public String getFormattedWriting52Score() { // getter formattedWriting52Score
        if (writing52Score != null) return formatScore(writing52Score); // có điểm câu 52 → ExamScoreDTO.formatScore() dòng 63
        if ("WAITING".equals(writing52Status)) return "Chờ chấm"; // đang chờ chấm
        return "—"; // chưa có
    }

    public String getFormattedWriting53Score() { // getter formattedWriting53Score
        if (writing53Score != null) return formatScore(writing53Score); // có điểm câu 53 → ExamScoreDTO.formatScore() dòng 63
        if ("WAITING".equals(writing53Status)) return "Chờ chấm"; // đang chờ chấm
        return "—"; // chưa có
    }

    public String getFormattedWriting54Score() { // getter formattedWriting54Score
        if (writing54Score != null) return formatScore(writing54Score); // có điểm câu 54 → ExamScoreDTO.formatScore() dòng 63
        if ("WAITING".equals(writing54Status)) return "Chờ chấm"; // đang chờ chấm
        return "—"; // chưa có
    }

    public boolean isWriting51Waiting() { return "WAITING".equals(writing51Status); } // câu 51 chờ chấm
    public boolean isWriting52Waiting() { return "WAITING".equals(writing52Status); } // câu 52 chờ chấm
    public boolean isWriting53Waiting() { return "WAITING".equals(writing53Status); } // câu 53 chờ chấm
    public boolean isWriting54Waiting() { return "WAITING".equals(writing54Status); } // câu 54 chờ chấm

    public boolean isWriting51Graded() { return "GRADED".equals(writing51Status); } // câu 51 đã chấm
    public boolean isWriting52Graded() { return "GRADED".equals(writing52Status); } // câu 52 đã chấm
    public boolean isWriting53Graded() { return "GRADED".equals(writing53Status); } // câu 53 đã chấm
    public boolean isWriting54Graded() { return "GRADED".equals(writing54Status); } // câu 54 đã chấm

    public boolean isWriting51Auto() { return "AUTO".equals(writing51Status); } // câu 51 chấm tự động
    public boolean isWriting52Auto() { return "AUTO".equals(writing52Status); } // câu 52 chấm tự động

    // ===== CÒN CÂU VIẾT CHỜ CHẤM? =====
    public boolean hasAnyWritingWaiting() {
        return isWriting51Waiting() || isWriting52Waiting() || isWriting53Waiting() || isWriting54Waiting(); // bất kỳ câu nào chờ
    }

    // ===== ĐÃ CÓ ĐIỂM CÂU VIẾT NÀO? =====
    public boolean hasAnyWritingScore() {
        return writing51Score != null || writing52Score != null || writing53Score != null || writing54Score != null; // bất kỳ câu nào có điểm
    }

    // Getters and Setters
    public double getTotalEarnedScore() { return totalEarnedScore; } // getter totalEarnedScore
    public void setTotalEarnedScore(double totalEarnedScore) { this.totalEarnedScore = totalEarnedScore; } // setter totalEarnedScore

    public double getTotalMaxScore() { return totalMaxScore; } // getter totalMaxScore
    public void setTotalMaxScore(double totalMaxScore) { this.totalMaxScore = totalMaxScore; } // setter totalMaxScore

    public int getTotalCorrect() { return totalCorrect; } // getter totalCorrect
    public void setTotalCorrect(int totalCorrect) { this.totalCorrect = totalCorrect; } // setter totalCorrect

    public int getTotalQuestions() { return totalQuestions; } // getter totalQuestions
    public void setTotalQuestions(int totalQuestions) { this.totalQuestions = totalQuestions; } // setter totalQuestions

    public boolean isHasListening() { return hasListening; } // getter hasListening
    public void setHasListening(boolean hasListening) { this.hasListening = hasListening; } // setter hasListening

    public int getListenCorrect() { return listenCorrect; } // getter listenCorrect
    public void setListenCorrect(int listenCorrect) { this.listenCorrect = listenCorrect; } // setter listenCorrect

    public int getListenTotal() { return listenTotal; } // getter listenTotal
    public void setListenTotal(int listenTotal) { this.listenTotal = listenTotal; } // setter listenTotal

    public double getListenScore() { return listenScore; } // getter listenScore
    public void setListenScore(double listenScore) { this.listenScore = listenScore; } // setter listenScore

    public double getListenMaxScore() { return listenMaxScore; } // getter listenMaxScore
    public void setListenMaxScore(double listenMaxScore) { this.listenMaxScore = listenMaxScore; } // setter listenMaxScore

    public double getListenPointPerQuestion() { return listenPointPerQuestion; } // getter listenPointPerQuestion
    public void setListenPointPerQuestion(double listenPointPerQuestion) { this.listenPointPerQuestion = listenPointPerQuestion; } // setter listenPointPerQuestion

    public boolean isHasReading() { return hasReading; } // getter hasReading
    public void setHasReading(boolean hasReading) { this.hasReading = hasReading; } // setter hasReading

    public int getReadCorrect() { return readCorrect; } // getter readCorrect
    public void setReadCorrect(int readCorrect) { this.readCorrect = readCorrect; } // setter readCorrect

    public int getReadTotal() { return readTotal; } // getter readTotal
    public void setReadTotal(int readTotal) { this.readTotal = readTotal; } // setter readTotal

    public double getReadScore() { return readScore; } // getter readScore
    public void setReadScore(double readScore) { this.readScore = readScore; } // setter readScore

    public double getReadMaxScore() { return readMaxScore; } // getter readMaxScore
    public void setReadMaxScore(double readMaxScore) { this.readMaxScore = readMaxScore; } // setter readMaxScore

    public double getReadPointPerQuestion() { return readPointPerQuestion; } // getter readPointPerQuestion
    public void setReadPointPerQuestion(double readPointPerQuestion) { this.readPointPerQuestion = readPointPerQuestion; } // setter readPointPerQuestion

    public boolean isHasWriting() { return hasWriting; } // getter hasWriting
    public void setHasWriting(boolean hasWriting) { this.hasWriting = hasWriting; } // setter hasWriting

    public Double getWritingTotalScore() { return writingTotalScore; } // getter writingTotalScore
    public void setWritingTotalScore(Double writingTotalScore) { this.writingTotalScore = writingTotalScore; } // setter writingTotalScore

    public double getWritingMaxScore() { return writingMaxScore; } // getter writingMaxScore
    public void setWritingMaxScore(double writingMaxScore) { this.writingMaxScore = writingMaxScore; } // setter writingMaxScore

    public Double getWriting51Score() { return writing51Score; } // getter writing51Score
    public void setWriting51Score(Double writing51Score) { this.writing51Score = writing51Score; } // setter writing51Score

    public Double getWriting52Score() { return writing52Score; } // getter writing52Score
    public void setWriting52Score(Double writing52Score) { this.writing52Score = writing52Score; } // setter writing52Score

    public Double getWriting53Score() { return writing53Score; } // getter writing53Score
    public void setWriting53Score(Double writing53Score) { this.writing53Score = writing53Score; } // setter writing53Score

    public Double getWriting54Score() { return writing54Score; } // getter writing54Score
    public void setWriting54Score(Double writing54Score) { this.writing54Score = writing54Score; } // setter writing54Score

    public String getWritingStatus() { return writingStatus; } // getter writingStatus
    public void setWritingStatus(String writingStatus) { this.writingStatus = writingStatus; } // setter writingStatus

    public String getWriting51Status() { return writing51Status; } // getter writing51Status
    public void setWriting51Status(String writing51Status) { this.writing51Status = writing51Status; } // setter writing51Status

    public String getWriting52Status() { return writing52Status; } // getter writing52Status
    public void setWriting52Status(String writing52Status) { this.writing52Status = writing52Status; } // setter writing52Status

    public String getWriting53Status() { return writing53Status; } // getter writing53Status
    public void setWriting53Status(String writing53Status) { this.writing53Status = writing53Status; } // setter writing53Status

    public String getWriting54Status() { return writing54Status; } // getter writing54Status
    public void setWriting54Status(String writing54Status) { this.writing54Status = writing54Status; } // setter writing54Status

    public String getWriting51Feedback() { return writing51Feedback; } // getter writing51Feedback
    public void setWriting51Feedback(String writing51Feedback) { this.writing51Feedback = writing51Feedback; } // setter writing51Feedback

    public String getWriting52Feedback() { return writing52Feedback; } // getter writing52Feedback
    public void setWriting52Feedback(String writing52Feedback) { this.writing52Feedback = writing52Feedback; } // setter writing52Feedback

    public String getWriting53Feedback() { return writing53Feedback; } // getter writing53Feedback
    public void setWriting53Feedback(String writing53Feedback) { this.writing53Feedback = writing53Feedback; } // setter writing53Feedback

    public String getWriting54Feedback() { return writing54Feedback; } // getter writing54Feedback
    public void setWriting54Feedback(String writing54Feedback) { this.writing54Feedback = writing54Feedback; } // setter writing54Feedback

    public String getGradeBadge() { return gradeBadge; } // getter gradeBadge
    public void setGradeBadge(String gradeBadge) { this.gradeBadge = gradeBadge; } // setter gradeBadge

    public String getGradeCss() { return gradeCss; } // getter gradeCss
    public void setGradeCss(String gradeCss) { this.gradeCss = gradeCss; } // setter gradeCss

    // DTO đại diện cho một lần làm đề trong bảng lịch sử
    // ===== HistoryItem: 1 DÒNG LỊCH SỬ THI (BIỂU ĐỒ TIẾN BỘ) =====
    public static class HistoryItem implements Serializable { // class con
        private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

        private Long id; // id (khoá chính)
        private String completedAt; // thời điểm hoàn thành
        private int correct; // đúng
        private int total; // tổng
        private double score; // điểm
        private double maxScore; // điểm tối đa
        private String formattedScore; // điểm dạng chữ
        private String gradeBadge; // nhãn xếp loại
        private String gradeCss; // class CSS màu xếp loại
        private boolean current; // hiện tại
        private boolean waiting; // còn câu chờ chấm

        public HistoryItem() { // constructor rỗng (JPA / Spring cần)
        }

        public Long getId() { return id; } // getter id
        public void setId(Long id) { this.id = id; } // setter id

        public String getCompletedAt() { return completedAt; } // getter completedAt
        public void setCompletedAt(String completedAt) { this.completedAt = completedAt; } // setter completedAt

        public int getCorrect() { return correct; } // getter correct
        public void setCorrect(int correct) { this.correct = correct; } // setter correct

        public int getTotal() { return total; } // getter total
        public void setTotal(int total) { this.total = total; } // setter total

        public double getScore() { return score; } // getter score
        public void setScore(double score) { this.score = score; } // setter score

        public double getMaxScore() { return maxScore; } // getter maxScore
        public void setMaxScore(double maxScore) { this.maxScore = maxScore; } // setter maxScore

        public String getFormattedScore() { return formattedScore; } // getter formattedScore
        public void setFormattedScore(String formattedScore) { this.formattedScore = formattedScore; } // setter formattedScore

        public String getGradeBadge() { return gradeBadge; } // getter gradeBadge
        public void setGradeBadge(String gradeBadge) { this.gradeBadge = gradeBadge; } // setter gradeBadge

        public String getGradeCss() { return gradeCss; } // getter gradeCss
        public void setGradeCss(String gradeCss) { this.gradeCss = gradeCss; } // setter gradeCss

        public boolean isCurrent() { return current; } // getter current
        public void setCurrent(boolean current) { this.current = current; } // setter current

        public boolean isWaiting() { return waiting; } // getter waiting
        public void setWaiting(boolean waiting) { this.waiting = waiting; } // setter waiting
    }
}
