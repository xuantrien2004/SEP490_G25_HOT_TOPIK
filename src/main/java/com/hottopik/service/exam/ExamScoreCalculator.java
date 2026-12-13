package com.hottopik.service.exam; // Gói service/exam

import com.hottopik.dto.ExamScoreDTO; // DTO kết quả điểm đề thi (trang kết quả)
import com.hottopik.dto.WritingSubmissionDTO; // DTO bài Viết
import com.hottopik.entity.exam.ExamAttempt; // Entity lượt làm bài
import com.hottopik.entity.exam.Skill; // Enum kỹ năng
import com.hottopik.entity.exam.Track; // Enum TOPIK I/II

import java.time.format.DateTimeFormatter; // Định dạng ngày giờ
import java.util.*; // List, Map...

// Lớp ExamScoreCalculator: tính điểm trang kết quả đề thi (Nghe, Đọc, Viết, tổng, xếp loại) và lịch sử các lần làm.
// Quy đổi điểm: TOPIK I Nghe 3.33đ/câu (đủ 30 câu đúng = 100), Đọc 2.5đ/câu (đủ 40 = 100); TOPIK II mỗi câu 2đ; Viết tối đa 100.
// Gọi từ LearnerExamController (trang kết quả / lịch sử làm đề).
public final class ExamScoreCalculator { // Lớp tiện ích tĩnh

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // Định dạng ngày giờ lịch sử

    // [Luồng] Constructor private: ExamScoreCalculator là lớp tiện ích chỉ có hàm static (gọi thẳng ExamScoreCalculator.tênHàm(...)), không tạo đối tượng
    private ExamScoreCalculator() { // Không cho tạo đối tượng
    }

    // ===== TÍNH ĐIỂM 1 LẦN LÀM (không có map bài đã gửi GV) =====
    // [Luồng] Gọi từ: LearnerExamController.result() dòng 355, ProgressService.buildMockBarStats() dòng 160
    public static ExamScoreDTO calculate(LearnerExamService.Paper paper,
                                         Map<Long, WritingSubmissionDTO> reviews, // reviews = đánh giá
                                         Map<String, String> creditedAnswers) { // creditedAnswers = credited Answers
        return calculate(paper, reviews, creditedAnswers, null); // Gọi bản đầy đủ → ExamScoreCalculator.calculate() dòng 34
    }

    // ===== TÍNH ĐIỂM 1 LẦN LÀM =====
    // paper: đề + lượt làm (LearnerExamService.Paper); reviews: promptId -> bài Viết của lượt này; creditedAnswers: câu được tính đúng (đã kiểm tra khi làm)
    // [Luồng] Gọi từ: ExamScoreCalculator.calculate() dòng 28, ProgressService.buildMockBarStats() dòng 160
    public static ExamScoreDTO calculate(LearnerExamService.Paper paper,
                                         Map<Long, WritingSubmissionDTO> reviews, // reviews = đánh giá
                                         Map<String, String> creditedAnswers, // creditedAnswers = credited Answers
                                         Map<Long, WritingSubmissionDTO> sentByPrompt) { // sentByPrompt = đề bài bởi gửi
        ExamScoreDTO dto = new ExamScoreDTO(); // DTO kết quả
        Track track = paper.track(); // Track của đề

        int listenCorrect = 0; // Số câu Nghe đúng
        int listenTotal = 0; // Tổng câu Nghe
        int readCorrect = 0; // Số câu Đọc đúng
        int readTotal = 0; // Tổng câu Đọc

        for (LearnerExamService.QuestionView q : paper.questions()) { // Duyệt từng câu trắc nghiệm
            boolean correct = (creditedAnswers != null && creditedAnswers.containsKey(q.key())) // Đúng nếu đã được ghi nhận đúng, hoặc lựa chọn khớp đáp án
                    || (q.selected() != null && q.answer() != null && q.selected().trim().equals(String.valueOf(q.answer())));

            if (q.skill() == Skill.LISTENING) { // Câu Nghe
                listenTotal++; // Tăng tổng
                if (correct) listenCorrect++; // Tăng đúng
            } else if (q.skill() == Skill.READING) { // Câu Đọc
                readTotal++; // Tăng tổng
                if (correct) readCorrect++; // Tăng đúng
            }
        }

        double listenScore = 0.0; // Điểm Nghe
        double listenMax = 0.0; // Điểm tối đa Nghe
        double listenPerQ = track == Track.TOPIK_I ? 3.33 : 2.0; // Điểm mỗi câu Nghe

        if (listenTotal > 0) { // Có phần Nghe
            dto.setHasListening(true); // Đánh dấu có Nghe
            dto.setListenCorrect(listenCorrect); // Số đúng
            dto.setListenTotal(listenTotal); // Tổng
            dto.setListenPointPerQuestion(listenPerQ); // Điểm/câu
            if (track == Track.TOPIK_I && listenTotal == 30 && listenCorrect == 30) { // TOPIK I đúng đủ 30 câu
                listenScore = 100.0; // Tròn 100
            } else { // trường hợp còn lại
                listenScore = Math.round(listenCorrect * listenPerQ * 100.0) / 100.0; // Đúng x điểm/câu, làm tròn 2 chữ số
            }
            listenMax = (track == Track.TOPIK_I && listenTotal == 30) ? 100.0 : Math.round(listenTotal * listenPerQ * 100.0) / 100.0; // Điểm tối đa (TOPIK I đủ 30 câu = 100)
            dto.setListenScore(listenScore); // Ghi điểm
            dto.setListenMaxScore(listenMax); // Ghi điểm tối đa
        }

        double readScore = 0.0; // Điểm Đọc
        double readMax = 0.0; // Điểm tối đa Đọc
        double readPerQ = track == Track.TOPIK_I ? 2.50 : 2.0; // Điểm mỗi câu Đọc

        if (readTotal > 0) { // Có phần Đọc
            dto.setHasReading(true); // Đánh dấu
            dto.setReadCorrect(readCorrect); // Số đúng
            dto.setReadTotal(readTotal); // Tổng
            dto.setReadPointPerQuestion(readPerQ); // Điểm/câu
            if (track == Track.TOPIK_I && readTotal == 40 && readCorrect == 40) { // TOPIK I đúng đủ 40 câu
                readScore = 100.0; // Tròn 100
            } else { // trường hợp còn lại
                readScore = Math.round(readCorrect * readPerQ * 100.0) / 100.0; // Đúng x điểm/câu
            }
            readMax = (track == Track.TOPIK_I && readTotal == 40) ? 100.0 : Math.round(readTotal * readPerQ * 100.0) / 100.0; // Điểm tối đa
            dto.setReadScore(readScore); // Ghi điểm
            dto.setReadMaxScore(readMax); // Ghi điểm tối đa
        }

        boolean hasWriting = paper.writing() != null && !paper.writing().isEmpty(); // Đề có phần Viết?
        dto.setHasWriting(hasWriting); // Ghi cờ

        if (hasWriting) { // Có Viết
            dto.setWritingMaxScore(100.0); // Viết tối đa 100
            double writingEarnedTotal = 0.0; // Tổng điểm Viết
            boolean anyWritingGradedOrAuto = false; // Có câu đã chấm/AI chấm
            boolean anyWritingWaiting = false; // Có câu đang chờ GV

            for (LearnerExamService.WritingView w : paper.writing()) { // Duyệt từng câu Viết
                // Chỉ dùng reviews của đúng lần làm này (attempt-scoped); không fallback sang sentByPrompt vì sentByPrompt chứa submission của các lần khác.
                WritingSubmissionDTO sub = (reviews != null) ? reviews.get(w.id()) : null; // Bài Viết của lượt này cho đề này → LearnerExamService.WritingView.id() dòng 45

                Double score = null; // Điểm câu
                String status = "NOT_SUBMITTED"; // Trạng thái câu
                String feedback = null; // Nhận xét

                if (sub != null) { // Có bài nộp
                    if ("graded".equalsIgnoreCase(sub.getStatus()) && sub.getTotalScore() != null) { // GV đã chấm
                        score = (double) sub.getTotalScore(); // Điểm GV
                        status = "GRADED"; // GRADED
                        feedback = sub.getOverallFeedback(); // Nhận xét GV
                        writingEarnedTotal += score; // Cộng điểm
                        anyWritingGradedOrAuto = true; // Đánh dấu
                    } else if ("waiting".equalsIgnoreCase(sub.getStatus())) { // Đang chờ GV
                        score = null; // Chưa có điểm
                        status = "WAITING"; // WAITING
                        feedback = "Đã gửi Giáo viên, đang chờ kết quả chấm."; // Thông báo
                        anyWritingWaiting = true; // Đánh dấu chờ
                    } else if (sub.getRejectReason() != null && !sub.getRejectReason().isBlank()) { // Bị GV từ chối
                        score = 0.0; // 0 điểm
                        status = "REJECTED"; // REJECTED
                        feedback = "Giáo viên từ chối chấm: " + sub.getRejectReason(); // Lý do
                    } else if ("submitted".equalsIgnoreCase(sub.getStatus())) { // Chỉ chấm AI
                        if (sub.getAiScore() != null) { // Có điểm AI
                            score = (double) sub.getAiScore(); // Điểm AI
                            status = "AUTO"; // AUTO
                            feedback = sub.getOverallFeedback(); // Nhận xét AI
                            writingEarnedTotal += score; // Cộng điểm
                            anyWritingGradedOrAuto = true; // Đánh dấu
                        } else if (sub.getTotalScore() != null) { // Có tổng điểm
                            score = (double) sub.getTotalScore(); // Dùng tổng điểm
                            status = "AUTO"; // AUTO
                            feedback = sub.getOverallFeedback(); // Nhận xét
                            writingEarnedTotal += score; // Cộng điểm
                            anyWritingGradedOrAuto = true; // Đánh dấu
                        } else { // Không có điểm
                            score = 0.0; // 0
                            status = "AUTO"; // AUTO
                            feedback = "Đã nộp bài."; // Thông báo
                            anyWritingGradedOrAuto = true; // Đánh dấu
                        }
                    } else { // Trạng thái khác (claimed, appeal...)
                        score = null; // Chưa có điểm
                        status = "WAITING"; // Coi như chờ
                        anyWritingWaiting = true; // Đánh dấu chờ
                    }
                } else { // Chưa có bài nộp
                    if (w.no() == 51 || w.no() == 52) { // Câu 51/52: tự chấm bằng luật
                        boolean hasAns = com.hottopik.service.WritingSubmissionService.hasAnswer(w.no(), w.selected()); // Gọi WritingSubmissionService.hasAnswer(): có nội dung?
                        if (hasAns) { // Có
                            Writing5152Evaluator.EvaluationResult eval = Writing5152Evaluator.evaluate( // Gọi Writing5152Evaluator.evaluate() dòng 41
                                    w.no(), w.selected(), w.keys1(), w.keys2(), w.modelAnswer()
                            );
                            score = eval.totalScore(); // Điểm
                            status = "AUTO"; // AUTO
                            feedback = eval.summary(); // Tóm tắt
                            writingEarnedTotal += score; // Cộng điểm
                            anyWritingGradedOrAuto = true; // Đánh dấu
                        } else { // Trống
                            score = 0.0; // 0
                            status = "EMPTY"; // EMPTY
                            feedback = "Chưa làm câu này"; // Thông báo
                        }
                    } else { // Câu 53/54 chưa gửi chấm
                        boolean hasAns = w.selected() != null && !w.selected().isBlank(); // Có nội dung?
                        score = null; // Chưa có điểm
                        status = hasAns ? "NOT_SUBMITTED" : "EMPTY"; // Trạng thái
                        feedback = hasAns ? "Bài viết đã lưu, chưa gửi Giáo viên chấm" : "Chưa làm câu này"; // Thông báo
                    }
                }

                if (w.no() == 51) { // Ghi kết quả câu 51
                    dto.setWriting51Score(score); // gọi dto.setWriting51Score()
                    dto.setWriting51Status(status); // gọi dto.setWriting51Status()
                    dto.setWriting51Feedback(feedback); // gọi dto.setWriting51Feedback()
                } else if (w.no() == 52) { // Câu 52
                    dto.setWriting52Score(score); // gọi dto.setWriting52Score()
                    dto.setWriting52Status(status); // gọi dto.setWriting52Status()
                    dto.setWriting52Feedback(feedback); // gọi dto.setWriting52Feedback()
                } else if (w.no() == 53) { // Câu 53
                    dto.setWriting53Score(score); // gọi dto.setWriting53Score()
                    dto.setWriting53Status(status); // gọi dto.setWriting53Status()
                    dto.setWriting53Feedback(feedback); // gọi dto.setWriting53Feedback()
                } else if (w.no() == 54) { // Câu 54
                    dto.setWriting54Score(score); // gọi dto.setWriting54Score()
                    dto.setWriting54Status(status); // gọi dto.setWriting54Status()
                    dto.setWriting54Feedback(feedback); // gọi dto.setWriting54Feedback()
                }
            }

            if (anyWritingGradedOrAuto) { // Có điểm
                dto.setWritingTotalScore(writingEarnedTotal); // Tổng Viết
                dto.setWritingStatus(anyWritingWaiting ? "PARTIAL" : "GRADED"); // Còn câu chờ -> PARTIAL
            } else if (anyWritingWaiting) { // Chỉ có câu chờ
                dto.setWritingTotalScore(null); // Chưa có điểm
                dto.setWritingStatus("WAITING"); // WAITING
            } else { // Chưa nộp
                dto.setWritingTotalScore(0.0); // 0
                dto.setWritingStatus("NOT_SUBMITTED"); // NOT_SUBMITTED
            }
        }

        dto.setTotalCorrect(listenCorrect + readCorrect); // Tổng câu đúng
        dto.setTotalQuestions(listenTotal + readTotal); // Tổng câu trắc nghiệm

        double totalEarned = 0.0; // Tổng điểm đạt
        double totalMax = 0.0; // Tổng điểm tối đa

        if (dto.isHasListening()) { // Cộng Nghe
            totalEarned += dto.getListenScore(); // cập nhật totalEarned
            totalMax += dto.getListenMaxScore(); // cập nhật totalMax
        }
        if (dto.isHasReading()) { // Cộng Đọc
            totalEarned += dto.getReadScore(); // cập nhật totalEarned
            totalMax += dto.getReadMaxScore(); // cập nhật totalMax
        }
        if (hasWriting) { // Cộng Viết
            totalMax += 100.0; // Tối đa thêm 100
            if (dto.getWritingTotalScore() != null) { // Có điểm Viết
                totalEarned += dto.getWritingTotalScore(); // Cộng
            }
        }

        dto.setTotalEarnedScore(Math.round(totalEarned * 100.0) / 100.0); // Ghi tổng (làm tròn)
        dto.setTotalMaxScore(totalMax); // Ghi tối đa

        double ratio = totalMax > 0 ? (totalEarned / totalMax) : 0.0; // Tỉ lệ đạt
        // [Luồng] Nhãn xếp loại: gradeBadge/gradeCss ghi vào ExamScoreDTO → LearnerExamController.result() đưa DTO vào Model tên "scoreSummary"
        //         → exam/result.html hiển thị bằng ${scoreSummary.gradeBadge} (chữ) và ${scoreSummary.gradeCss} (màu badge)
        if (ratio >= 0.80) { // >= 80%
            dto.setGradeBadge("Xuất sắc"); // Xuất sắc
            dto.setGradeCss("success"); // Màu xanh
        } else if (ratio >= 0.50) { // >= 50%
            dto.setGradeBadge("Đạt"); // Đạt
            dto.setGradeCss("warning"); // Màu vàng
        } else { // < 50%
            dto.setGradeBadge("Cần cố gắng"); // Cần cố gắng
            dto.setGradeCss("danger"); // Màu đỏ
        }

        return dto; // Trả DTO
    }

    // ===== LỊCH SỬ CÁC LẦN LÀM (rút gọn) =====
    // [Luồng] Gọi từ: LearnerExamController.result() dòng 359
    public static List<ExamScoreDTO.HistoryItem> calculateHistory(LearnerExamService.Paper paper) {
        return calculateHistory(paper, null, null); // Gọi bản đầy đủ → ExamScoreCalculator.calculateHistory() dòng 266
    }

    // ===== LỊCH SỬ CÁC LẦN LÀM (có điểm lần hiện tại) =====
    // [Luồng] Gọi từ: LearnerExamController.result() dòng 359
    public static List<ExamScoreDTO.HistoryItem> calculateHistory(LearnerExamService.Paper paper, ExamScoreDTO currentScore) {
        return calculateHistory(paper, currentScore, null); // Gọi bản đầy đủ → ExamScoreCalculator.calculateHistory() dòng 266
    }

    // ===== LỊCH SỬ CÁC LẦN LÀM =====
    // currentScore: điểm đã tính của lần đang xem; allReviews: attemptId -> (promptId -> bài Viết)
    // [Luồng] Gọi từ: ExamScoreCalculator.calculateHistory() dòng 254, ExamScoreCalculator.calculateHistory() dòng 260
    public static List<ExamScoreDTO.HistoryItem> calculateHistory(LearnerExamService.Paper paper,
                                                                  ExamScoreDTO currentScore, // currentScore = điểm hiện tại
                                                                  Map<Long, Map<Long, WritingSubmissionDTO>> allReviews) { // allReviews = tất cả đánh giá
        List<ExamScoreDTO.HistoryItem> list = new ArrayList<>(); // Kết quả
        if (paper.history() == null) return list; // Không có lịch sử

        Track track = paper.track(); // Track
        Long currentAttemptId = paper.attempt().getId(); // Id lần đang xem

        for (ExamAttempt a : paper.history()) { // Duyệt từng lần làm
            ExamScoreDTO.HistoryItem item = new ExamScoreDTO.HistoryItem(); // Dòng lịch sử
            item.setId(a.getId()); // Id lần làm
            boolean isCur = a.getId().equals(currentAttemptId); // Là lần đang xem?
            item.setCurrent(isCur); // Đánh dấu
            item.setCompletedAt(a.getCompletedAt() != null ? a.getCompletedAt().format(TIME_FORMAT) : "—"); // Thời điểm nộp
            item.setCorrect(a.getCorrect()); // Số câu đúng
            item.setTotal(a.getTotal()); // Tổng câu

            if (isCur && currentScore != null) { // Lần đang xem: dùng điểm đã tính
                item.setScore(currentScore.getTotalEarnedScore()); // Điểm
                item.setMaxScore(currentScore.getTotalMaxScore()); // Tối đa
                item.setFormattedScore(currentScore.getFormattedTotalScore() + " / " + currentScore.getFormattedMaxScore()); // Chuỗi điểm
                item.setGradeBadge(currentScore.getGradeBadge()); // Xếp loại
                item.setGradeCss(currentScore.getGradeCss()); // Màu
                item.setWaiting(currentScore.hasAnyWritingWaiting()); // Có câu chờ chấm → ExamScoreDTO.hasAnyWritingWaiting() dòng 136
            } else { // Lần khác: tính lại
                Map<String, String> answers = CheckedAnswers.read(a.getAnswersJson()); // Đáp án đã chọn của lần đó → CheckedAnswers.read() dòng 15
                Map<String, String> credited = CheckedAnswers.read(a.getCreditedAnswersJson()); // Câu được tính đúng của lần đó → CheckedAnswers.read() dòng 15

                double mcEarned = 0.0; // Điểm trắc nghiệm
                double mcMax = 0.0; // Tối đa trắc nghiệm

                if (paper.questions() != null && !paper.questions().isEmpty()) { // Có danh sách câu
                    if (track == Track.TOPIK_I) { // TOPIK I
                        int listenCorrect = 0, listenTotal = 0; // Nghe đúng/tổng
                        int readCorrect = 0, readTotal = 0; // Đọc đúng/tổng
                        for (LearnerExamService.QuestionView q : paper.questions()) { // Duyệt câu
                            boolean ok = (answers.get(q.key()) != null && q.answer() != null && answers.get(q.key()).trim().equals(String.valueOf(q.answer()))) // Đúng?
                                    || credited.containsKey(q.key());
                            if (q.skill() == Skill.LISTENING) { // Nghe
                                listenTotal++; // Tăng tổng
                                if (ok) listenCorrect++; // Tăng đúng
                            } else if (q.skill() == Skill.READING) { // Đọc
                                readTotal++; // Tăng tổng
                                if (ok) readCorrect++; // Tăng đúng
                            }
                        }

                        if (listenTotal > 0 && readTotal > 0) { // Có cả Nghe và Đọc
                            double lScore = (listenTotal == 30 && listenCorrect == 30) ? 100.0 : Math.round(listenCorrect * 3.33 * 100.0) / 100.0; // Điểm Nghe
                            double rScore = (readTotal == 40 && readCorrect == 40) ? 100.0 : Math.round(readCorrect * 2.50 * 100.0) / 100.0; // Điểm Đọc
                            mcEarned = lScore + rScore; // Tổng
                            mcMax = ((listenTotal == 30) ? 100.0 : Math.round(listenTotal * 3.33 * 100.0) / 100.0) // Tối đa
                                    + ((readTotal == 40) ? 100.0 : Math.round(readTotal * 2.50 * 100.0) / 100.0);
                        } else if (listenTotal > 0) { // Chỉ Nghe
                            mcEarned = (listenTotal == 30 && listenCorrect == 30) ? 100.0 : Math.round(listenCorrect * 3.33 * 100.0) / 100.0; // Điểm
                            mcMax = (listenTotal == 30) ? 100.0 : Math.round(listenTotal * 3.33 * 100.0) / 100.0; // Tối đa
                        } else if (readTotal > 0) { // Chỉ Đọc
                            mcEarned = (readTotal == 40 && readCorrect == 40) ? 100.0 : Math.round(readCorrect * 2.50 * 100.0) / 100.0; // Điểm
                            mcMax = (readTotal == 40) ? 100.0 : Math.round(readTotal * 2.50 * 100.0) / 100.0; // Tối đa
                        } else { // Không có câu nào (dữ liệu cũ)
                            if (paper.kind() == com.hottopik.entity.exam.ExamKind.LISTENING) { // Đề mini Nghe
                                mcEarned = (a.getTotal() == 30 && a.getCorrect() == 30) ? 100.0 : Math.round(a.getCorrect() * 3.33 * 100.0) / 100.0; // Theo số đúng đã lưu
                                mcMax = a.getTotal() == 30 ? 100.0 : Math.round(a.getTotal() * 3.33 * 100.0) / 100.0; // Tối đa
                            } else if (paper.kind() == com.hottopik.entity.exam.ExamKind.READING) { // Đề mini Đọc
                                mcEarned = Math.round(a.getCorrect() * 2.50 * 100.0) / 100.0; // Điểm
                                mcMax = Math.round(a.getTotal() * 2.50 * 100.0) / 100.0; // Tối đa
                            } else { // Khác
                                double ratio = a.getTotal() > 0 ? ((double) a.getCorrect() / a.getTotal()) : 0.0; // Tỉ lệ
                                mcEarned = Math.round(ratio * 200.0 * 10.0) / 10.0; // Quy về thang 200
                                mcMax = 200.0; // Tối đa 200
                            }
                        }
                    } else { // TOPIK II: 2 điểm/câu
                        mcEarned = Math.round(a.getCorrect() * 2.0 * 100.0) / 100.0; // Điểm
                        mcMax = Math.round(a.getTotal() * 2.0 * 100.0) / 100.0; // Tối đa
                    }
                } else if (a.getTotal() > 0) { // Không có danh sách câu nhưng có số câu
                    if (track == Track.TOPIK_I) { // TOPIK I
                        if (paper.kind() == com.hottopik.entity.exam.ExamKind.LISTENING) { // Mini Nghe
                            mcEarned = (a.getTotal() == 30 && a.getCorrect() == 30) ? 100.0 : Math.round(a.getCorrect() * 3.33 * 100.0) / 100.0; // Điểm
                            mcMax = a.getTotal() == 30 ? 100.0 : Math.round(a.getTotal() * 3.33 * 100.0) / 100.0; // Tối đa
                        } else if (paper.kind() == com.hottopik.entity.exam.ExamKind.READING) { // Mini Đọc
                            mcEarned = Math.round(a.getCorrect() * 2.50 * 100.0) / 100.0; // Điểm
                            mcMax = Math.round(a.getTotal() * 2.50 * 100.0) / 100.0; // Tối đa
                        } else { // Khác
                            double ratio = ((double) a.getCorrect() / a.getTotal()); // Tỉ lệ
                            mcEarned = Math.round(ratio * 200.0 * 10.0) / 10.0; // Quy về 200
                            mcMax = 200.0; // Tối đa
                        }
                    } else { // TOPIK II
                        mcEarned = Math.round(a.getCorrect() * 2.0 * 100.0) / 100.0; // Điểm
                        mcMax = Math.round(a.getTotal() * 2.0 * 100.0) / 100.0; // Tối đa
                    }
                }

                double totalEarned = mcEarned; // Tổng điểm
                double totalMax = mcMax; // Tổng tối đa
                boolean anyWaiting = false; // Có câu chờ chấm

                if (paper.writing() != null && !paper.writing().isEmpty()) { // Có phần Viết
                    totalMax += 100.0; // Tối đa thêm 100
                    Map<Long, WritingSubmissionDTO> attemptReviews = (allReviews != null) ? allReviews.get(a.getId()) : null; // Bài Viết của lần đó
                    for (LearnerExamService.WritingView w : paper.writing()) { // Duyệt câu Viết
                        WritingSubmissionDTO sub = (attemptReviews != null) ? attemptReviews.get(w.id()) : null; // Bài của câu → LearnerExamService.WritingView.id() dòng 45
                        if (sub != null) { // Có bài
                            if ("graded".equalsIgnoreCase(sub.getStatus()) && sub.getTotalScore() != null) { // Đã chấm
                                totalEarned += sub.getTotalScore(); // Cộng điểm GV
                            } else if ("waiting".equalsIgnoreCase(sub.getStatus()) || ("submitted".equalsIgnoreCase(sub.getStatus()) && (sub.getRejectReason() == null || sub.getRejectReason().isBlank()))) { // Đang chờ hoặc chưa gửi
                                anyWaiting = true; // Đánh dấu chờ
                            }
                        } else { // Không có bài
                            if (w.no() == 51 || w.no() == 52) { // Câu 51/52
                                String ans = answers.get("w" + w.id()); // Câu trả lời đã lưu (khóa "w" + id đề) → LearnerExamService.WritingView.id() dòng 45
                                if (com.hottopik.service.WritingSubmissionService.hasAnswer(w.no(), ans)) { // Có nội dung
                                    Writing5152Evaluator.EvaluationResult eval = Writing5152Evaluator.evaluate( // Tự chấm bằng luật → Writing5152Evaluator.evaluate() dòng 41
                                            w.no(), ans, w.keys1(), w.keys2(), w.modelAnswer()
                                    );
                                    totalEarned += eval.totalScore(); // Cộng điểm
                                }
                            }
                        }
                    }
                }

                totalEarned = Math.round(totalEarned * 100.0) / 100.0; // Làm tròn
                item.setScore(totalEarned); // Điểm
                item.setMaxScore(totalMax); // Tối đa
                item.setFormattedScore(ExamScoreDTO.formatScore(totalEarned) + " / " + ExamScoreDTO.formatScore(totalMax)); // Chuỗi điểm → ExamScoreDTO.formatScore() dòng 63
                item.setWaiting(anyWaiting); // Có câu chờ

                double ratio = totalMax > 0 ? (totalEarned / totalMax) : 0.0; // Tỉ lệ
                if (anyWaiting && totalEarned == 0 && a.getTotal() == 0) { // Chỉ có Viết đang chờ
                    item.setGradeBadge("Chờ chấm"); // Chờ chấm
                    item.setGradeCss("warning"); // Màu vàng
                } else if (ratio >= 0.80) { // >= 80%
                    item.setGradeBadge("Xuất sắc"); // Xuất sắc
                    item.setGradeCss("success"); // Xanh
                } else if (ratio >= 0.50) { // >= 50%
                    item.setGradeBadge("Đạt"); // Đạt
                    item.setGradeCss("warning"); // Vàng
                } else { // < 50%
                    item.setGradeBadge("Cần cố gắng"); // Cần cố gắng
                    item.setGradeCss("danger"); // Đỏ
                }
            }

            list.add(item); // Thêm dòng
        }

        return list; // Trả danh sách
    }
}
