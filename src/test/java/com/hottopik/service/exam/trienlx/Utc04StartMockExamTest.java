package com.hottopik.service.exam.trienlx; // gói unit test của TrienLX

import com.hottopik.dto.UserDTO; // DTO người dùng
import com.hottopik.entity.exam.*; // Exam, ExamAttempt, Skill, Track…
import com.hottopik.service.CoinService; // service Xu (mở khoá đề bằng Xu)
import com.hottopik.service.exam.ExamDomainException; // lỗi nghiệp vụ của module đề thi
import com.hottopik.service.exam.LearnerExamService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean
import org.springframework.web.server.ResponseStatusException; // lỗi HTTP (401…)

import java.util.Map; // map

import static org.junit.jupiter.api.Assertions.*; // các hàm assert

/**
 * UTC04 – LearnerExamService.start(Long userId, Long examId, boolean retry, boolean isVip).
 * Excel: sheet "UTC04_startMockExam".
 * Luồng thật: nút "Làm bài" ở exam/library.html → LearnerExamController.start() → LearnerExamService.start()
 * → ExamRepository (đề) + ExamAttemptRepository (lượt thi) → bảng exams, exam_attempts → redirect /lam-bai/{id}.
 */
class Utc04StartMockExamTest extends TrienlxTestSupport { // kế thừa phần dùng chung

    @Autowired LearnerExamService service; // service thi thử
    @Autowired CoinService coins; // service Xu

    static final long VIP = 94001L; // học viên VIP
    static final long FREE = 94002L; // học viên miễn phí
    Exam olderFull; // đề Full TOPIK I cũ hơn (bị khoá với tài khoản miễn phí)
    Exam full1; // đề Full TOPIK I mới nhất = đề miễn phí mặc định
    Exam mini; // đề Mini Đọc

    @BeforeEach // trước mỗi case
    void exams() { // dựng đề thi và học viên
        hideExistingSources(); // ẩn dữ liệu khởi tạo
        exams.findAll().forEach(e -> { e.setStatus(ExamStatus.DRAFT); exams.save(e); }); // ẩn đề khởi tạo để đề test là đề Full mới nhất
        olderFull = exam(Track.TOPIK_I, ExamKind.FULL, 2, 2, 40, 60, 0); // đề Full cũ
        full1 = exam(Track.TOPIK_I, ExamKind.FULL, 2, 3, 40, 60, 0); // đề Full mới nhất: 2 câu Nghe (40 phút), 3 câu Đọc (60 phút)
        mini = exam(Track.TOPIK_I, ExamKind.READING, 0, 2, 0, 60, 0); // Mini Đọc 60 phút
        user(VIP, "STUDENT", true); // học viên VIP
        user(FREE, "STUDENT", false); // học viên miễn phí
    }

    @Test @DisplayName("UTC04 UTCID01 N: VIP bắt đầu Full TOPIK I → phần Nghe, 2400 s / 3600 s / 0 s, đồng hồ 2400 s")
    void UTC04_UTCID01_vipStartsTopik1Full() {
        ExamAttempt a = service.start(VIP, full1.getId(), false, true); // gọi hàm
        assertEquals(Skill.LISTENING, a.getCurrentSkill()); // bắt đầu từ phần Nghe
        assertEquals(2400, a.getListeningSeconds()); // 40 phút Nghe
        assertEquals(3600, a.getReadingSeconds()); // 60 phút Đọc
        assertEquals(0, a.getWritingSeconds()); // TOPIK I không có Viết
        assertEquals(2400, a.getRemainingSeconds()); // đồng hồ = giờ phần Nghe
        assertEquals(full1.getItems().size(), a.getTotal()); // total = số câu trắc nghiệm
    }

    @Test @DisplayName("UTC04 UTCID02 N: Full TOPIK II có Viết 51–54 → Nghe 3600 s, Đọc 4200 s, Viết 3000 s")
    void UTC04_UTCID02_vipStartsTopik2Full() {
        Exam t2 = exam(Track.TOPIK_II, ExamKind.FULL, 2, 2, 60, 70, 50, prompt(51), prompt(52), prompt(53), prompt(54)); // đề Full TOPIK II
        ExamAttempt a = service.start(VIP, t2.getId(), false, true); // gọi hàm
        assertEquals(Skill.LISTENING, a.getCurrentSkill()); // phần đầu là Nghe
        assertEquals(3600, a.getListeningSeconds()); // 60 phút
        assertEquals(4200, a.getReadingSeconds()); // 70 phút
        assertEquals(3000, a.getWritingSeconds()); // 50 phút
    }

    @Test @DisplayName("UTC04 UTCID03 N: Mini Đọc → phần Đọc, đồng hồ = readingSeconds = 3600 s, listeningSeconds null")
    void UTC04_UTCID03_miniReading() {
        ExamAttempt a = service.start(VIP, mini.getId(), false, true); // gọi hàm
        assertEquals(Skill.READING, a.getCurrentSkill()); // phần Đọc
        assertEquals(3600, a.getRemainingSeconds()); // đồng hồ 60 phút
        assertEquals(3600, a.getReadingSeconds()); // cột giây Đọc
        assertNull(a.getListeningSeconds()); // Mini Đọc không có Nghe
    }

    @Test @DisplayName("UTC04 UTCID04 N: đã có lượt Mini đang tạm dừng → trả lại đúng lượt đó (làm tiếp)")
    void UTC04_UTCID04_resumePausedAttempt() {
        ExamAttempt first = service.start(VIP, mini.getId(), false, true); // lượt đầu
        String key = "q" + mini.getItems().get(0).getId(); // key câu 1
        service.save(VIP, first.getId(), Map.of(key, "1"), true, false); // trả lời 1 câu rồi Lưu và thoát
        assertEquals(first.getId(), service.start(VIP, mini.getId(), false, true).getId()); // mở lại → cùng id
    }

    @Test @DisplayName("UTC04 UTCID05 N: retry = true → luôn tạo lượt mới")
    void UTC04_UTCID05_retryCreatesNewAttempt() {
        ExamAttempt first = service.start(VIP, mini.getId(), false, true); // lượt đầu
        assertNotEquals(first.getId(), service.start(VIP, mini.getId(), true, true).getId()); // retry → id khác
    }

    @Test @DisplayName("UTC04 UTCID06 N: học viên miễn phí làm đề Full mới nhất (đề miễn phí mặc định) → tạo lượt")
    void UTC04_UTCID06_freeLearnerStartsDefaultFreeFull() {
        assertEquals(full1.getId(), service.getFreeMockExamId(Track.TOPIK_I)); // xác nhận đề mới nhất là đề miễn phí
        assertNotNull(service.start(FREE, full1.getId(), false, false).getId()); // tạo lượt thành công
    }

    @Test @DisplayName("UTC04 UTCID07 A: học viên miễn phí làm Mini Đọc → ExamDomainException yêu cầu VIP / Xu")
    void UTC04_UTCID07_freeLearnerBlockedOnMini() {
        ExamDomainException e = assertThrows(ExamDomainException.class, () -> service.start(FREE, mini.getId(), false, false)); // gọi hàm
        assertEquals("Đề thi này yêu cầu tài khoản VIP hoặc mở khóa bằng Xu. Học viên miễn phí được làm 1 đề Full Mock TOPIK I và 1 đề Full Mock TOPIK II!", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC04 UTCID08 N: học viên miễn phí đã mở khoá đề Full cũ bằng 150 Xu → tạo lượt")
    void UTC04_UTCID08_freeLearnerStartsUnlockedFull() {
        setCoins(FREE, 150); // nạp đúng 150 Xu
        UserDTO free = user(FREE, "STUDENT", false); // DTO học viên miễn phí
        coins.redeemFullMockExam(free, olderFull.getId()); // mở khoá đề Full cũ bằng Xu (CoinService)
        assertNotNull(service.start(FREE, olderFull.getId(), false, false).getId()); // tạo lượt thành công
    }

    @Test @DisplayName("UTC04 UTCID09 A: đề DRAFT (chưa phát hành) → ExamDomainException")
    void UTC04_UTCID09_draftExamIsRejected() {
        Exam draft = exam(Track.TOPIK_I, ExamKind.READING, 0, 1, 0, 60, 0); // đề mới
        draft.setStatus(ExamStatus.DRAFT); // chuyển về DRAFT
        exams.saveAndFlush(draft); // lưu
        ExamDomainException e = assertThrows(ExamDomainException.class, () -> service.start(VIP, draft.getId(), false, true)); // gọi hàm
        assertEquals("Đề này hiện chưa được phát hành hoặc chưa đủ dữ liệu để làm bài.", e.getMessage()); // thông báo
    }

    @Test @DisplayName("UTC04 UTCID10 A: userId null (chưa đăng nhập) → HTTP 401")
    void UTC04_UTCID10_guestIsUnauthorized() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.start(null, mini.getId(), false, true)); // gọi hàm
        assertEquals(401, e.getStatusCode().value()); // mã 401
        assertEquals("Vui lòng đăng nhập để làm bài.", e.getReason()); // lý do
    }
}
