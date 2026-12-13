package com.hottopik.service.exam.trienlx; // gói chứa unit test của TrienLX (Report 5: UTC01–UTC11, UTC63–UTC70)

import com.hottopik.dto.UserDTO; // DTO người dùng (thứ controller lưu trong session)
import com.hottopik.entity.exam.*; // entity ngân hàng câu hỏi, đề thi, đề Viết
import com.hottopik.repository.exam.ExamRepository; // repository đề thi
import com.hottopik.repository.exam.ExamSourceRepository; // repository nguồn đề
import com.hottopik.repository.exam.QuestionGroupRepository; // repository nhóm câu (đoạn văn / audio dùng chung)
import com.hottopik.repository.exam.QuestionRepository; // repository câu trắc nghiệm
import com.hottopik.repository.exam.WritingPromptRepository; // repository đề Viết 51–54
import jakarta.persistence.EntityManager; // chạy câu SQL thuần để tạo user với id cố định
import org.springframework.beans.factory.annotation.Autowired; // Spring tiêm bean vào test
import org.springframework.boot.test.context.SpringBootTest; // khởi động toàn bộ ứng dụng Spring cho test
import org.springframework.test.context.ActiveProfiles; // chọn profile cấu hình
import org.springframework.transaction.annotation.Transactional; // mỗi test chạy trong transaction riêng

import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu danh sách
import java.util.UUID; // sinh chuỗi ngẫu nhiên để mã không trùng

/**
 * Phần dùng chung cho unit test của TrienLX (Report5_Unit_Test.xlsx, các sheet UTC01–UTC11 và UTC63–UTC70).
 * Mỗi class con ứng với 1 sheet UTC; mỗi hàm test đặt tên theo mẫu UTCxx_UTCIDyy_... để tìm nhanh từ file Excel.
 * Chạy trên H2 in-memory (profile "test", file src/test/resources/application-test.properties);
 * @Transactional làm mọi dữ liệu test tự rollback sau mỗi hàm, nên các case không ảnh hưởng nhau.
 */
@SpringBootTest // nạp đầy đủ Spring context: service, repository, H2 giống khi chạy thật
@ActiveProfiles("test") // dùng application-test.properties (H2, tắt seeder lịch sử, không gọi AI thật)
@Transactional // mỗi hàm test tự rollback khi kết thúc
abstract class TrienlxTestSupport { // lớp cha trừu tượng, không tự chạy

    @Autowired EntityManager em; // Spring tiêm EntityManager để chạy SQL thuần
    @Autowired ExamSourceRepository sources; // Spring tiêm repository nguồn đề
    @Autowired QuestionGroupRepository groups; // Spring tiêm repository nhóm câu
    @Autowired QuestionRepository questions; // Spring tiêm repository câu hỏi
    @Autowired WritingPromptRepository prompts; // Spring tiêm repository đề Viết
    @Autowired ExamRepository exams; // Spring tiêm repository đề thi

    /**
     * Tạo (nếu chưa có) 1 dòng trong bảng users với id cố định, rồi trả UserDTO giống session đăng nhập.
     * Dùng SQL thuần vì entity User sinh id tự tăng, còn Excel ghi id cụ thể (91001, 165001…).
     */
    UserDTO user(long id, String role, boolean vip) { // id = mã user, role = STUDENT/MENTOR…, vip = có gói VIP không
        UserDTO u = new UserDTO(); // tạo DTO người dùng
        u.setId(id); // gán id
        u.setEmail("utc" + id + "@hottopik.test"); // email riêng theo id
        u.setFullName("Người kiểm thử " + id); // họ tên hiển thị
        u.setDisplayName(u.getFullName()); // tên hiển thị = họ tên
        u.setRole(role); // vai trò
        u.setVip(vip); // cờ VIP (bình thường do SubscriptionSessionInterceptor gán)
        em.createNativeQuery("INSERT INTO users (id,email,password_hash,display_name,role,status,timezone,coin_balance,daily_goal_minutes,studied_days,failed_login_count,created_at,updated_at) " // câu INSERT vào bảng users
                        + "SELECT ?1,?2,'test-only',?3,?4,'ACTIVE','Asia/Ho_Chi_Minh',0,20,0,0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP WHERE NOT EXISTS (SELECT 1 FROM users WHERE id=?1)") // chỉ chèn khi id chưa tồn tại
                .setParameter(1, id).setParameter(2, u.getEmail()).setParameter(3, u.getFullName()).setParameter(4, role) // truyền tham số
                .executeUpdate(); // chạy câu lệnh
        return u; // trả DTO cho test dùng
    }

    /** Đặt số dư Xu của user bằng SQL thuần (cột users.coin_balance). */
    void setCoins(long userId, int coins) { // userId = mã user, coins = số Xu cần đặt
        em.createNativeQuery("UPDATE users SET coin_balance=?1 WHERE id=?2").setParameter(1, coins).setParameter(2, userId).executeUpdate(); // cập nhật số dư
        em.clear(); // xoá cache JPA để lần đọc sau lấy số dư mới từ DB
    }

    /** Chuyển mọi nguồn đề đang có (dữ liệu khởi tạo) sang DRAFT để chỉ dữ liệu do test tạo được dùng. */
    void hideExistingSources() { // gọi trong @BeforeEach của test luyện tập / thi
        sources.findAll().forEach(s -> { s.setStatus(SourceStatus.DRAFT); sources.save(s); }); // nguồn DRAFT không vào pool luyện tập
    }

    /** Tạo 1 nguồn đề ACTIVE (không phải nguồn đánh giá đầu vào) để chứa câu hỏi test. */
    ExamSource activeSource(Track track) { // track = TOPIK I / TOPIK II
        ExamSource s = new ExamSource(); // tạo nguồn mới
        s.setName("Nguồn UTC " + UUID.randomUUID()); // tên không trùng
        s.setTrack(track); // cấp thi
        s.setExpectedCount(1); // số câu dự kiến (bắt buộc, không ảnh hưởng test)
        s.setAssessment(false); // không phải nguồn kiểm tra đầu vào
        s.setCopyrightNote("Câu kiểm thử nội bộ"); // ghi chú bản quyền (bắt buộc)
        s.setStatus(SourceStatus.ACTIVE); // ACTIVE để câu được dùng cho luyện tập / thi
        return sources.saveAndFlush(s); // INSERT vào exam_sources
    }

    /** Tạo 1 nhóm câu (đoạn văn / audio dùng chung) cho dạng typeCode. */
    QuestionGroup group(ExamSource source, String typeCode, Skill skill, int size) { // size = số câu trong nhóm
        QuestionGroup g = new QuestionGroup(); // tạo nhóm
        g.setSource(source); // thuộc nguồn
        g.setTypeCode(typeCode); // mã dạng câu
        g.setSkill(skill); // kỹ năng Nghe / Đọc
        g.setSize(size); // số câu
        g.setGroupKey("G-" + UUID.randomUUID()); // khoá nhóm không trùng
        g.setPassageKo("지문 " + UUID.randomUUID()); // đoạn văn dùng chung
        return groups.saveAndFlush(g); // INSERT vào question_groups
    }

    /** Tạo 1 câu trắc nghiệm ACTIVE; đáp án đúng = answer. */
    Question question(ExamSource source, QuestionGroup group, String typeCode, Skill skill, int originalNo, int answer, QuestionPurpose purpose) {
        Question q = new Question(); // tạo câu
        q.setSource(source); // thuộc nguồn
        q.setGroup(group); // thuộc nhóm
        q.setTypeCode(typeCode); // mã dạng
        q.setTrack(source.getTrack()); // cấp thi theo nguồn
        q.setSkill(skill); // kỹ năng
        q.setOriginalNo(originalNo); // số câu chuẩn (vị trí trong đề TOPIK)
        q.setPromptKo("문제 " + UUID.randomUUID()); // đề tiếng Hàn
        q.setOption1("A"); q.setOption2("B"); q.setOption3("C"); q.setOption4("D"); // 4 phương án
        q.setAnswerIndex(answer); // đáp án đúng
        q.setExplanationVi("Giải thích"); // giải thích tiếng Việt
        q.setPurpose(purpose); // mục đích: luyện / thi
        q.setStatus(QuestionStatus.ACTIVE); // ACTIVE
        q.setContentHash("utc-" + UUID.randomUUID()); // mã băm nội dung không trùng
        q.setCode("U" + UUID.randomUUID().toString().replace("-", "").substring(0, 11)); // mã câu không trùng
        return questions.saveAndFlush(q); // INSERT vào questions
    }

    /** Nạp vào ngân hàng {@code copies} bản cho MỖI vị trí của dạng typeCode (dạng 1 câu: mỗi vị trí 1 nhóm; dạng nhóm: mỗi khối 1 nhóm). */
    List<Question> bankForType(String typeCode, int copies) { // copies = số bản sao mỗi vị trí
        com.hottopik.service.exam.QuestionTypeDef type = com.hottopik.service.exam.QuestionTypeCatalog.byCode(typeCode).orElseThrow(); // đọc định nghĩa dạng từ catalog
        List<Question> created = new ArrayList<>(); // danh sách câu đã tạo
        for (int c = 0; c < copies; c++) { // lặp số bản sao
            ExamSource source = activeSource(type.track()); // mỗi bản sao là 1 nguồn riêng
            for (List<Integer> block : type.blocks()) { // duyệt các khối số câu của dạng
                QuestionGroup g = group(source, typeCode, type.skill(), block.size()); // 1 nhóm cho mỗi khối
                for (Integer no : block) created.add(question(source, g, typeCode, type.skill(), no, 2, QuestionPurpose.PRACTICE)); // mỗi vị trí 1 câu, đáp án đúng = 2
            }
        }
        return created; // trả các câu đã tạo
    }

    /** Tạo 1 đề Viết ACTIVE câu {@code no}; đáp án ㉠/㉡ chuẩn dùng cho câu 51. */
    WritingPrompt prompt(int no) { // no = 51..54
        WritingPrompt p = new WritingPrompt(); // tạo đề Viết
        p.setCode("W" + UUID.randomUUID().toString().substring(0, 18)); // mã không trùng
        p.setNo(no); // số câu
        p.setPromptKo("문제 " + UUID.randomUUID()); // đề tiếng Hàn
        p.setKeys1("모집합니다"); // đáp án ㉠
        p.setKeys2("연락해 주십시오"); // đáp án ㉡
        p.setModelAnswer("㉠ 모집합니다 ㉡ 연락해 주십시오"); // bài mẫu
        p.setStatus(QuestionStatus.ACTIVE); // ACTIVE
        return prompts.saveAndFlush(p); // INSERT vào writing_prompts
    }

    /** Tạo đề thi PUBLISHED: Nghe nL câu, Đọc nR câu (đáp án đúng = 1), kèm các đề Viết (nếu có). */
    Exam exam(Track track, ExamKind kind, int listen, int read, int listenMin, int readMin, int writeMin, WritingPrompt... writing) {
        ExamSource source = activeSource(track); // nguồn chứa câu của đề
        Exam e = new Exam(); // tạo đề
        e.setName("Đề UTC " + kind + " " + UUID.randomUUID().toString().substring(0, 6)); // tên đề
        e.setCode("EX" + UUID.randomUUID().toString().replace("-", "").substring(0, 10)); // mã đề không trùng
        e.setTrack(track); // cấp thi
        e.setKind(kind); // loại đề: FULL / LISTENING / READING / WRITING
        e.setStatus(ExamStatus.PUBLISHED); // đã phát hành
        e.setListeningMinutes(listenMin); // phút Nghe
        e.setReadingMinutes(readMin); // phút Đọc
        e.setWritingMinutes(writeMin); // phút Viết
        int no = 1; // số thứ tự câu trong đề
        for (int i = 0; i < listen; i++, no++) { // thêm câu Nghe
            QuestionGroup g = group(source, "I-N1", Skill.LISTENING, 1); // nhóm 1 câu
            e.getItems().add(new ExamItem(e, Skill.LISTENING, no, "I-N1", question(source, g, "I-N1", Skill.LISTENING, 1, 1, QuestionPurpose.EXAM))); // ExamItem nối đề với câu
        }
        for (int i = 0; i < read; i++, no++) { // thêm câu Đọc
            QuestionGroup g = group(source, "I-D3", Skill.READING, 1); // nhóm 1 câu
            e.getItems().add(new ExamItem(e, Skill.READING, no, "I-D3", question(source, g, "I-D3", Skill.READING, 40, 1, QuestionPurpose.EXAM))); // ExamItem Đọc
        }
        for (WritingPrompt w : writing) { // gắn đề Viết vào đúng ô 51–54
            switch (w.getNo()) { case 51 -> e.setWriting51(w); case 52 -> e.setWriting52(w); case 53 -> e.setWriting53(w); default -> e.setWriting54(w); } // theo số câu
        }
        return exams.saveAndFlush(e); // INSERT vào exams + exam_items
    }
}
