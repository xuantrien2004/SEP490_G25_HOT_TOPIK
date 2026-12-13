package com.hottopik.service.exam; // gói com.hottopik.service.exam

import com.hottopik.entity.exam.WritingCriterion; // entity tiêu chí chấm Viết
import com.hottopik.repository.exam.WritingCriterionRepository; // truy vấn bảng writing_criteria
import org.slf4j.Logger; // ghi log
import org.slf4j.LoggerFactory; // tạo logger
import org.springframework.boot.ApplicationArguments; // tham số khởi động
import org.springframework.boot.ApplicationRunner; // chạy 1 lần khi ứng dụng khởi động xong
import org.springframework.core.annotation.Order; // thứ tự chạy
import org.springframework.stereotype.Component; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.util.ArrayList; // danh sách động
import java.util.List; // danh sách

// ===== WritingCriteriaSeeder: NẠP TIÊU CHÍ CHẤM VIẾT 51–54 MẶC ĐỊNH =====
// Nội dung lấy từ tài liệu "Tiêu chí chấm kỹ năng Viết" (câu 51–54, bảng thang mức câu 53/54, quy tắc giấy kẻ ô).
// Chỉ chạy khi bảng writing_criteria còn trống (cài đặt lần đầu hoặc Content Manager đã xóa hết):
// không ghi đè hay tạo lại từng tiêu chí Content Manager đã sửa / xóa.
@Component // Spring bean
@Order(26) // chạy sau GrammarDataSeeder (25)
public class WritingCriteriaSeeder implements ApplicationRunner { // khai báo class

    private static final Logger log = LoggerFactory.getLogger(WritingCriteriaSeeder.class); // logger

    private final WritingCriterionRepository repo; // truy vấn bảng writing_criteria

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean WritingCriteriaSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public WritingCriteriaSeeder(WritingCriterionRepository repo) { // Spring truyền repository
        this.repo = repo; // gán repository
    }

    // Spring tự gọi 1 lần khi ứng dụng khởi động xong
    @Override
    @Transactional // giao dịch ghi
    public void run(ApplicationArguments args) { // args = tham số khởi động (không dùng)
        if (repo.count() > 0) return; // đã có dữ liệu: giữ nguyên những gì Content Manager quản lý
        List<WritingCriterion> rows = defaults(); // danh sách mặc định → WritingCriteriaSeeder.defaults() dòng 46
        repo.saveAll(rows); // INSERT hàng loạt
        log.info("Đã nạp {} tiêu chí chấm kỹ năng Viết mặc định (câu 51–54).", rows.size()); // ghi log
    }

    // Hàm phụ: danh sách tiêu chí mặc định theo tài liệu
    // [Luồng] Gọi từ: WritingCriteriaSeeder.run() dòng 39
    static List<WritingCriterion> defaults() {
        List<WritingCriterion> list = new ArrayList<>(); // kết quả

        // ----- CÂU 51 (10 điểm): điền câu vào văn bản thực dụng -----
        add(list, 51, 1, "Mục tiêu dạng câu", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Dạng câu hỏi này đánh giá khả năng xây dựng mạch nội dung.\n" // nội dung tiêu chí (nối dòng sau)
                + "Bạn nên đọc các mẩu quảng cáo, thông báo, hướng dẫn… thường gặp trong đời sống hằng ngày, và tìm hiểu xem chúng được sắp xếp như thế nào, dùng những cách diễn đạt và ngữ pháp gì."); // dòng cuối nội dung
        add(list, 51, 2, "Cách chuẩn bị câu trả lời", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Khi chuẩn bị câu trả lời, điều quan trọng là nắm được nội dung ở phía trước và phía sau chỗ trống.\n" // nội dung tiêu chí (nối dòng sau)
                + "Hãy đọc kỹ các câu đứng trước và sau ㉠ và ㉡ để nội dung nối tiếp một cách tự nhiên."); // dòng cuối nội dung
        add(list, 51, 3, "Chỗ trống ㉠", 5, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Ví dụ (đề mẫu: thư mời tân gia): Với ㉠, nếu trả lời ‘집들이를 할까 합니다.’ “Tôi định tổ chức tiệc tân gia” hoặc ‘집들이를 할 생각입니다.’ “Tôi đang nghĩ đến việc tổ chức tiệc tân gia”, tức là có dùng từ vựng “집들이를 하다” “tổ chức tiệc tân gia (mừng nhà mới)” và ngữ pháp như “(으)ㄹ까 하다” “định …” hoặc “할 생각입니다” “đang nghĩ đến việc …”, thì bạn sẽ được 5 điểm."); // dòng cuối nội dung
        add(list, 51, 4, "Chỗ trống ㉡", 5, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Ví dụ (đề mẫu: thư mời tân gia): Với ㉡, nếu trả lời ‘○월 ○일 ○시에 와 주시겠습니까?’ “Anh/chị có thể đến vào ○ giờ ngày ○ tháng ○ được không ạ?” hoặc ‘○월 ○일 ○시에 시간이 괜찮으신지요?’ “Vào ○ giờ ngày ○ tháng ○ anh/chị có rảnh không ạ?” thì bạn sẽ được 5 điểm. Bạn có thể dùng các từ vựng như ‘○월 ○일 ○시’에 ‘오다’ “đến vào ○ giờ ngày ○ tháng ○”, “thế nào”, “rảnh, tiện”, và ngữ pháp như ‘-(으)시겠습니까?’, ‘-(으)신지요?’ “anh/chị có … không ạ?” phù hợp với ngữ cảnh."); // dòng cuối nội dung
        add(list, 51, 5, "Trường hợp bị trừ điểm & lưu ý", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Sẽ bị trừ điểm nếu dùng từ vựng và ngữ pháp không phù hợp với ngữ cảnh.\n" // nội dung tiêu chí (nối dòng sau)
                + "Sẽ bị trừ điểm nếu thêm nội dung không cần thiết làm sai lệch ý nghĩa ban đầu.\n" // nội dung tiêu chí (nối dòng sau)
                + "Sẽ bị trừ điểm nếu viết sai chính tả, hoặc đuôi câu không đúng với thể văn (trang trọng hay không) của bài.\n" // nội dung tiêu chí (nối dòng sau)
                + "Chú ý không viết lại các từ đứng trước và sau dấu ( ) vào câu trả lời.\n" // nội dung tiêu chí (nối dòng sau)
                + "Chú ý chỉ viết một câu trong câu trả lời."); // dòng cuối nội dung

        // ----- CÂU 52 (10 điểm): điền câu vào đoạn văn giải thích -----
        add(list, 52, 1, "Mục tiêu dạng câu", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Dạng câu hỏi này đánh giá khả năng xây dựng mạch văn. Bạn nên đọc nhiều loại văn bản khác nhau và tìm hiểu cách triển khai nội dung, cách nối câu với câu và cách dùng từ nối."); // dòng cuối nội dung
        add(list, 52, 2, "Cách chuẩn bị câu trả lời", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Khi chuẩn bị câu trả lời, điều quan trọng là nắm được nội dung ở phía trước và phía sau chỗ trống.\n" // nội dung tiêu chí (nối dòng sau)
                + "Hãy đọc kỹ các câu đứng trước và sau ㉠ và ㉡ để nội dung nối tiếp một cách tự nhiên và không làm sai lệch ý nghĩa ban đầu."); // dòng cuối nội dung
        add(list, 52, 3, "Chỗ trống ㉠", 5, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Ví dụ (đề mẫu: khen ngợi trẻ): Với ㉠, nếu trả lời như ‘칭찬을 하면 잘 성장할 것이다’ “Nếu được khen thì (trẻ) sẽ lớn lên tốt” thì bạn sẽ được 5 điểm. Bạn có thể dùng các cách diễn đạt ‘칭찬을 하다’ “khen” và ‘잘 성장하다’ “lớn lên tốt, phát triển tốt” cùng ngữ pháp ‘-(으)면 -(으)ㄹ 것이다’ “nếu … thì sẽ …” phù hợp với mạch văn."); // dòng cuối nội dung
        add(list, 52, 4, "Chỗ trống ㉡", 5, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Ví dụ (đề mẫu: khen ngợi trẻ): Với ㉡, nếu trả lời như ‘아이들에게 칭찬을 자주 하는 것이 좋다.’ “Nên thường xuyên khen trẻ” thì bạn sẽ được 5 điểm, vì đã dùng cách diễn đạt ‘아이들에게 칭찬을 자주 하다’ “thường xuyên khen trẻ” và ngữ pháp ‘-(으)ㄴ/는 것이 좋다’ “nên …, … thì tốt” phù hợp với mạch văn."); // dòng cuối nội dung
        add(list, 52, 5, "Trường hợp bị trừ điểm & lưu ý", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Sẽ bị trừ điểm nếu dùng cách diễn đạt hoặc ngữ pháp không phù hợp với ngữ cảnh.\n" // nội dung tiêu chí (nối dòng sau)
                + "Sẽ bị trừ điểm nếu thêm nội dung không cần thiết làm sai lệch ý nghĩa ban đầu.\n" // nội dung tiêu chí (nối dòng sau)
                + "Sẽ bị trừ điểm nếu viết sai chính tả, hoặc đuôi câu không đúng với thể văn (trang trọng hay không) của bài.\n" // nội dung tiêu chí (nối dòng sau)
                + "Chú ý không viết lại các từ đứng trước và sau dấu ( ) vào câu trả lời."); // dòng cuối nội dung

        // ----- CÂU 53 (30 điểm): viết đoạn văn từ tư liệu / biểu đồ -----
        add(list, 53, 1, "Mục tiêu dạng câu", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Dạng câu hỏi này đánh giá khả năng sử dụng thông tin được cho và viết bài theo chủ đề.\n" // nội dung tiêu chí (nối dòng sau)
                + "Bạn nên luyện tập so sánh, phân tích và viết về thông tin trong nhiều loại biểu đồ, sơ đồ khác nhau."); // dòng cuối nội dung
        add(list, 53, 2, "Nội dung / Thực hiện yêu cầu", 7, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Bài viết phải thực hiện được tất cả các yêu cầu của đề và thể hiện nội dung một cách phong phú, đa dạng.\n" // nội dung tiêu chí (nối dòng sau)
                + "Ví dụ (đề mẫu: Internet): Bài phải bao gồm đầy đủ “ưu điểm và nhược điểm của Internet” và “chúng ta nên sử dụng Internet như thế nào cho tốt”, đồng thời phải trình bày đầy đủ các nội dung liên quan.\n" // nội dung tiêu chí (nối dòng sau)
                + "Phải hiểu, diễn giải và trình bày chính xác tư liệu được cho. Ngoài ra, phần kết luận phải dựa trên tư liệu. Chú ý không tự ý diễn giải tư liệu hoặc viết ý kiến cá nhân không liên quan đến tư liệu.\n" // nội dung tiêu chí (nối dòng sau)
                + "Thang mức: Cao A 7 · B 6 | Trung bình C 4–5 · D 3 | Thấp E 2 · F 0–1."); // dòng cuối nội dung
        add(list, 53, 3, "Triển khai bài viết / Cấu trúc", 7, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Bài viết phải được triển khai mạch lạc, có cấu trúc mở bài – thân bài – kết bài trong khoảng 200–300 ký tự (số ô trên giấy viết bài).\n" // nội dung tiêu chí (nối dòng sau)
                + "Thang mức: Cao A 7 · B 6 | Trung bình C 4–5 · D 3 | Thấp E 2 · F 0–1."); // dòng cuối nội dung
        add(list, 53, 4, "Sử dụng ngôn ngữ (x2)", 16, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Nên viết câu bằng từ vựng và ngữ pháp từ trình độ trung cấp trở lên, và sử dụng ngôn ngữ một cách đa dạng, phong phú.\n" // nội dung tiêu chí (nối dòng sau)
                + "Phải viết đúng thể văn viết. Sẽ bị trừ điểm nếu dùng văn nói hoặc kết thúc câu bằng ‘-ㅂ/습니다, -아/어요’.\n" // nội dung tiêu chí (nối dòng sau)
                + "Không viết thành các ý gạch đầu dòng.\n" // nội dung tiêu chí (nối dòng sau)
                + "Thang mức (điểm mức × 2): Cao A 8 · B 7 | Trung bình C 5–6 · D 4 | Thấp E 3 · F 0–2."); // dòng cuối nội dung

        // ----- CÂU 54 (50 điểm): bài văn nghị luận -----
        add(list, 54, 1, "Mục tiêu dạng câu", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Dạng câu hỏi này đánh giá khả năng viết bài thể hiện suy nghĩ của mình một cách logic theo chủ đề và yêu cầu được đưa ra.\n" // nội dung tiêu chí (nối dòng sau)
                + "Bạn nên luyện tập sắp xếp suy nghĩ và lập luận của mình về các chủ đề mang tính xã hội, rồi tổ chức chúng một cách logic để hoàn thành bài viết."); // dòng cuối nội dung
        add(list, 54, 2, "Nội dung / Thực hiện yêu cầu", 12, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Bài viết phải thực hiện được tất cả các yêu cầu của đề và thể hiện nội dung một cách phong phú, đa dạng.\n" // nội dung tiêu chí (nối dòng sau)
                + "Ví dụ (đề mẫu: ô nhiễm môi trường): Bài phải trình bày đầy đủ các nội dung liên quan: “những vấn đề do ô nhiễm môi trường gây ra”, “những nỗ lực để giảm ô nhiễm môi trường” và “những cách thực hành”.\n" // nội dung tiêu chí (nối dòng sau)
                + "Thang mức: Cao A 11–12 · B 9–10 | Trung bình C 7–8 · D 5–6 | Thấp E 3–4 · F 0–2."); // dòng cuối nội dung
        add(list, 54, 3, "Triển khai bài viết / Cấu trúc", 12, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Bài viết phải được triển khai một cách logic và có cấu trúc mở bài – thân bài – kết bài.\n" // nội dung tiêu chí (nối dòng sau)
                + "Khi chuyển sang nội dung khác, bạn cũng nên xuống dòng sang đoạn mới.\n" // nội dung tiêu chí (nối dòng sau)
                + "Thang mức: Cao A 11–12 · B 9–10 | Trung bình C 7–8 · D 5–6 | Thấp E 3–4 · F 0–2."); // dòng cuối nội dung
        add(list, 54, 4, "Sử dụng ngôn ngữ (x2)", 26, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Phải sử dụng ngôn ngữ đa dạng, phong phú, viết câu bằng từ vựng và ngữ pháp trình độ trung cấp và cao cấp.\n" // nội dung tiêu chí (nối dòng sau)
                + "Cùng một nội dung, nếu viết bằng từ vựng trình độ cao hơn thì bạn sẽ được điểm cao hơn ở hạng mục “Sử dụng ngôn ngữ”.\n" // nội dung tiêu chí (nối dòng sau)
                + "Phải viết đúng thể văn viết. Sẽ bị trừ điểm nếu dùng văn nói hoặc kết thúc câu bằng ‘-ㅂ/습니다, -아/어요’.\n" // nội dung tiêu chí (nối dòng sau)
                + "Không viết thành các ý gạch đầu dòng.\n" // nội dung tiêu chí (nối dòng sau)
                + "Thang mức (điểm mức × 2): Cao A 12–13 · B 10–11 | Trung bình C 8–9 · D 6–7 | Thấp E 4–5 · F 0–3."); // dòng cuối nội dung

        // ----- QUY TẮC CHUNG CÂU 53–54: viết trên giấy kẻ ô (원고지) -----
        add(list, 0, 1, "Quy tắc viết trên giấy kẻ ô (원고지)", null, // thêm 1 tiêu chí (câu, thứ tự, tên, điểm tối đa) → WritingCriteriaSeeder.add() dòng 135
                "Nội dung được dịch từ tài liệu do trang web chính thức của TOPIK công bố năm 2018.\n" // nội dung tiêu chí (nối dòng sau)
                + "1. Mỗi ô viết một chữ.\n" // nội dung tiêu chí (nối dòng sau)
                + "2. Khi bắt đầu bài viết và khi xuống đoạn mới, để trống ô đầu tiên của dòng và viết từ ô thứ hai.\n" // nội dung tiêu chí (nối dòng sau)
                + "3. Trong cùng một đoạn, không để trống ô đầu tiên của dòng (trừ khi bắt đầu đoạn mới). Nếu chỗ cần viết cách rơi vào cuối dòng mà không còn ô trống, thì viết luôn vào ô đầu tiên của dòng tiếp theo, không để trống. (Có đánh dấu “v” để chỉ chỗ viết cách hay không cũng được.)\n" // nội dung tiêu chí (nối dòng sau)
                + "4. Mỗi ô viết hai chữ số Ả Rập.\n" // nội dung tiêu chí (nối dòng sau)
                + "5. Về nguyên tắc, mỗi ô viết một dấu câu. Tuy nhiên, dấu gạch ngang (ー) và dấu chấm lửng (……) thì viết trong hai ô.\n" // nội dung tiêu chí (nối dòng sau)
                + "6. Sau dấu chấm hỏi (?) và dấu chấm than (!) thì để trống một ô. Tuy nhiên, sau dấu chấm (.), dấu phẩy (,) hoặc dấu hai chấm (:) thì không cần để trống.\n" // nội dung tiêu chí (nối dòng sau)
                + "7. Nếu chữ đã chiếm ô cuối cùng của dòng và không còn ô cho dấu câu, thì viết dấu câu vào ô cuối cùng cùng với chữ đó."); // dòng cuối nội dung
        return list; // trả danh sách
    }

    // Hàm phụ: tạo 1 tiêu chí và thêm vào danh sách
    // [Luồng] Gọi từ: WritingCriteriaSeeder.defaults() dòng 50, 53, 56 …
    private static void add(List<WritingCriterion> list, int questionNo, int order, String title, Integer maxScore, String content) {
        WritingCriterion c = new WritingCriterion(); // tiêu chí mới
        c.setQuestionNo(questionNo); // câu áp dụng
        c.setSortOrder(order); // thứ tự hiển thị
        c.setTitle(title); // tên tiêu chí
        c.setMaxScore(maxScore); // điểm tối đa (null = hướng dẫn)
        c.setContent(content); // mô tả
        c.setUpdatedBy("Hệ thống"); // người tạo
        list.add(c); // thêm vào danh sách
    }
}
