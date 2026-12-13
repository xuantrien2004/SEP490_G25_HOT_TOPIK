// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO: GrammarLevelSummaryDTO, GrammarTypeDTO...
import com.hottopik.dto.*;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;

// List, Map, ArrayList...
import java.util.*;
// Gom stream thành danh sách
import java.util.stream.Collectors;

// Service nội dung chung cho cổng Content Manager: bộ đếm ngữ pháp, tóm tắt cấp ngữ pháp (thẻ TOPIK 1..6),
// và vài hàm cũ dạng mẫu (đổi trạng thái đề, nhập đề mẫu).
// Dùng bởi ContentPortalController
@Service
public class ContentManagementService { // khai báo class ContentManagementService

    // Service mẫu ngữ pháp
    @Autowired
    private GrammarService grammarService; // service ngữ pháp

    // Service nhóm ngữ pháp
    @Autowired
    private GrammarGroupService grammarGroupService; // service ngữ pháp nhóm

    // Repository câu hỏi (không bắt buộc)
    @Autowired(required = false)
    private com.hottopik.repository.exam.QuestionRepository questionRepository; // repo câu hỏi

    // Tổng số mẫu ngữ pháp (lỗi -> 0)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public int getTotalGrammarCount() {
        try { // bắt lỗi cho khối lệnh bên dưới
            return grammarService.getAllGrammars().size(); // trả kết quả của grammarService.getAllGrammars() → GrammarService.getAllGrammars() dòng 71
        } catch (Exception e) { // nếu gặp lỗi Exception
            return 0; // trả 0
        }
    }

    // Số mẫu ngữ pháp đang ACTIVE
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public int getActiveGrammarCount() {
        try { // bắt lỗi cho khối lệnh bên dưới
            return (int) grammarService.getAllGrammars().stream().filter(g -> "ACTIVE".equalsIgnoreCase(g.getStatus())).count(); // trả kết quả của grammarService.getAllGrammars() → GrammarService.getAllGrammars() dòng 71
        } catch (Exception e) { // nếu gặp lỗi Exception
            return 0; // trả 0
        }
    }

    // Số mẫu ngữ pháp không ACTIVE
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public int getInactiveGrammarCount() {
        try { // bắt lỗi cho khối lệnh bên dưới
            return (int) grammarService.getAllGrammars().stream().filter(g -> !"ACTIVE".equalsIgnoreCase(g.getStatus())).count(); // trả kết quả của grammarService.getAllGrammars() → GrammarService.getAllGrammars() dòng 71
        } catch (Exception e) { // nếu gặp lỗi Exception
            return 0; // trả 0
        }
    }

    // Tổng số nhóm ngữ pháp
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public int getTotalGrammarTypeCount() {
        try { // bắt lỗi cho khối lệnh bên dưới
            return grammarGroupService.getAllGroups().size(); // trả kết quả của grammarGroupService.getAllGroups() → GrammarGroupService.getAllGroups() dòng 51
        } catch (Exception e) { // nếu gặp lỗi Exception
            return 0; // trả 0
        }
    }

    // ===== TÓM TẮT 6 CẤP NGỮ PHÁP =====
    // Dùng cho tầng 1 (thẻ TOPIK 1..6) ở ContentPortalController.grammarPage()
    // Mỗi cấp: số nhóm (GrammarGroupService.getGroupsByLevel) + số mẫu (GrammarService.filterGrammars)
    // [Luồng] Gọi từ: ContentPortalController.grammarPage() dòng 367
    public List<GrammarLevelSummaryDTO> getGrammarLevelSummaries() {
        // Kết quả
        List<GrammarLevelSummaryDTO> list = new ArrayList<>();
        // Tên hiển thị theo cấp (vị trí 0 bỏ trống)
        String[] levelNames = {"", "TOPIK I · Cấp 1", "TOPIK I · Cấp 2", "TOPIK II · Cấp 3", "TOPIK II · Cấp 4", "TOPIK II · Cấp 5", "TOPIK II · Cấp 6"};
        for (int i = 1; i <= 6; i++) { // vòng lặp theo chỉ số
            // Cấp dạng short
            final short lvl = (short) i;
            int typeCount = 0; // typeCount = 0
            int gramCount = 0; // gramCount = 0
            try { // bắt lỗi cho khối lệnh bên dưới
                // Số nhóm của cấp
                typeCount = grammarGroupService.getGroupsByLevel(lvl).size(); // → GrammarGroupService.getGroupsByLevel() dòng 60
                // Số mẫu của cấp
                gramCount = grammarService.filterGrammars(lvl, null, null, null).size(); // → GrammarService.filterGrammars() dòng 108
            } catch (Exception ignored) {} // nếu gặp lỗi Exception

            // Thêm thẻ cấp
            list.add(new GrammarLevelSummaryDTO(i, levelNames[i], typeCount, gramCount, true));
        }
        return list; // trả list
    }

    // ===== CÁC THẺ NHÓM NGỮ PHÁP CỦA 1 CẤP =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public List<GrammarTypeDTO> getGrammarTypesForLevel(int level) {
        try { // bắt lỗi cho khối lệnh bên dưới
            // Mỗi nhóm -> GrammarTypeDTO (id, tên, cấp, số mẫu, mô tả, đang bật)
            return grammarGroupService.getGroupsByLevel((short) level).stream().map(g -> // → GrammarGroupService.getGroupsByLevel() dòng 60
                    new GrammarTypeDTO( // tạo mới GrammarTypeDTO
                            g.getId(), // gọi g.getId()
                            g.getNameVi(), // gọi g.getNameVi()
                            (int) g.getLevel(), // gọi g.getLevel()
                            grammarService.getGrammarsByGroup(g.getId()).size(), // gọi grammarService.getGrammarsByGroup() → GrammarService.getGrammarsByGroup() dòng 153
                            "Nhóm ngữ pháp số " + g.getGroupNo(), // tiếp chuỗi của dòng trên
                            true // tiếp câu lệnh của dòng trên
                    )
            ).collect(Collectors.toList()); // tiếp câu lệnh của dòng trên
        } catch (Exception e) { // nếu gặp lỗi Exception
            // Lỗi -> rỗng
            return new ArrayList<>();
        }
    }

    // Đổi trạng thái phát hành đề (mẫu: chỉ trả true khi có id)
    // [Luồng] Gọi từ: ContentPortalController.toggleExamStatus() dòng 206
    public boolean toggleMockTestStatus(Long testId) {
        return testId != null; // trả testId != null
    }

    // Nhập đề mẫu (chỉ trả lại số câu)
    // [Luồng] Gọi từ: ContentPortalController.importExam() dòng 301
    public int importExamsMock(String fileName, int questionCount) {
        return questionCount; // trả questionCount
    }

    // Tổng số câu hỏi trong ngân hàng (không có repository / lỗi -> 0)
    // [Luồng] Gọi từ: ContentPortalController.dashboard() dòng 166
    public int getTotalQuestionCount() {
        if (questionRepository != null) { // nếu questionRepository có giá trị
            try { // bắt lỗi cho khối lệnh bên dưới
                return (int) questionRepository.count(); // trả kết quả của questionRepository.count()
            } catch (Exception ignored) {} // nếu gặp lỗi Exception
        }
        return 0; // trả 0
    }
}
