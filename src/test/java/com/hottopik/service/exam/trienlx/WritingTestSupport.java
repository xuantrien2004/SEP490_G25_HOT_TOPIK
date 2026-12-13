package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.UserDTO; // DTO người dùng
import com.hottopik.dto.WritingSubmissionDTO; // bài Viết đã nộp
import com.hottopik.entity.UserNotification; // thông báo gửi học viên
import com.hottopik.entity.exam.WritingPrompt; // đề Viết
import com.hottopik.repository.UserNotificationRepository; // repository thông báo
import com.hottopik.service.WritingSubmissionService; // service bài Viết
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean

import java.util.Map; // map

/**
 * Phần dùng chung cho các sheet về bài Viết gửi Giáo viên (UTC09, UTC10, UTC69, UTC70):
 * học viên VIP, học viên miễn phí, 2 Giáo viên (role MENTOR) và 4 đề Viết ACTIVE câu 51–54.
 */
abstract class WritingTestSupport extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired WritingSubmissionService writing; // service bài Viết
    @Autowired UserNotificationRepository notifications; // đọc thông báo gửi học viên

    static final String ESSAY = "저는 한국어를 공부하면서 많은 것을 배웠습니다. 매일 꾸준히 연습하는 것이 중요하다고 생각합니다."; // bài luận tiếng Hàn mẫu
    UserDTO vip; // học viên VIP
    UserDTO free; // học viên miễn phí
    UserDTO mentor1; // Giáo viên 1
    UserDTO mentor2; // Giáo viên 2
    WritingPrompt p51, p52, p53, p54; // 4 đề Viết

    @BeforeEach // trước mỗi case
    void people() { // dựng người dùng và đề
        vip = user(970001L, "STUDENT", true); // học viên VIP
        free = user(970002L, "STUDENT", false); // học viên miễn phí
        mentor1 = user(970101L, "MENTOR", false); // Giáo viên 1
        mentor2 = user(970102L, "MENTOR", false); // Giáo viên 2
        p51 = prompt(51); p52 = prompt(52); p53 = prompt(53); p54 = prompt(54); // 4 đề ACTIVE
    }

    /** Học viên VIP gửi câu 53 trong lượt thi attemptId cho Giáo viên → bài "waiting". */
    WritingSubmissionDTO sendQ53(long attemptId) { // attemptId = id lượt thi
        return writing.submitExam(vip, p53.getId(), ESSAY, attemptId, "Đề UTC"); // gọi WritingSubmissionService.submitExam()
    }

    /** Gửi câu 53 rồi Giáo viên 1 nhận chấm → bài "claimed". */
    WritingSubmissionDTO claimedQ53() {
        WritingSubmissionDTO s = sendQ53(990001L); // gửi
        writing.claimSubmission(s.getId(), mentor1); // Giáo viên 1 nhận chấm
        return s; // trả bài
    }

    /** Câu 53 đã được Giáo viên 1 chấm 18 điểm. */
    WritingSubmissionDTO gradedQ53() {
        WritingSubmissionDTO s = claimedQ53(); // bài đã nhận
        writing.gradeSubmission(s.getId(), mentor1, Map.of(), 18, "Bài khá", null, null, null); // chấm 18/30
        return s; // trả bài
    }

    /** Đọc lại bài theo id. */
    WritingSubmissionDTO reload(String id) { return writing.getById(id).orElseThrow(); } // gọi WritingSubmissionService.getById()

    /** Số thông báo của học viên. */
    long notificationsOf(long userId) { return notifications.findAll().stream().map(UserNotification::getUserId).filter(id -> id == userId).count(); } // đếm theo userId
}
