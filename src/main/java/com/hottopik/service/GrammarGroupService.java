
// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Form nhóm ngữ pháp (id, cấp, tên)
import com.hottopik.dto.GrammarGroupForm;
// Entity nhóm ngữ pháp (dbo.grammar_groups)
import com.hottopik.entity.GrammarGroup;
// Repository nhóm ngữ pháp
import com.hottopik.repository.GrammarGroupRepository;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Thời điểm (không dùng)
import java.time.LocalDateTime;
// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Service đồng bộ thời gian thực (SSE)
import com.hottopik.service.VocabularySyncService;

// Service quản lý nhóm ngữ pháp theo cấp TOPIK 1–6: tạo / đổi tên (không trùng tên trong cùng cấp,
// tối đa 14 nhóm mỗi cấp) và ẩn / hiện nhóm.
// Dùng bởi ContentPortalController (Kho Ngữ pháp), GrammarExcelService, TheoryController (học viên)
@Service
public class GrammarGroupService { // khai báo class GrammarGroupService

    // Repository nhóm ngữ pháp
    private final GrammarGroupRepository grammarGroupRepository;

    // Service SSE để báo thay đổi cho các tab khác (không bắt buộc)
    @Autowired(required = false)
    private VocabularySyncService syncService; // service đồng bộ

    // Constructor: Spring truyền repository vào
    // [Luồng] Constructor: Spring tự tạo bean GrammarGroupService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public GrammarGroupService(
            GrammarGroupRepository grammarGroupRepository) { // grammarGroupRepository = repo ngữ pháp nhóm
        this.grammarGroupRepository = grammarGroupRepository; // gán grammarGroupRepository do Spring truyền vào
    }

    // ===== MỌI NHÓM =====
    // Lấy tất cả nhóm, sắp xếp theo cấp TOPIK và số nhóm
    // [Luồng] Gọi từ: ContentManagementService.getTotalGrammarTypeCount() dòng 68, ContentPortalController.grammarPage() dòng 360, 408
    @Transactional(readOnly = true)
    public List<GrammarGroup> getAllGroups() { // hàm getAllGroups: lấy tất cả nhóm (trả List<GrammarGroup>)
        return grammarGroupRepository // trả grammarGroupRepository
                .findAllByOrderByLevelAscGroupNoAsc(); // gọi tiếp findAllByOrderByLevelAscGroupNoAsc()
    }

    // ===== NHÓM THEO CẤP =====
    // Lấy danh sách nhóm theo cấp TOPIK
    // [Luồng] Gọi từ: ContentManagementService.getGrammarLevelSummaries() dòng 90, ContentManagementService.getGrammarTypesForLevel() dòng 106, ContentPortalController.grammarPage() dòng 377, ContentPortalController.checkDeleteGrammarType() dòng 859
    @Transactional(readOnly = true)
    public List<GrammarGroup> getGroupsByLevel(Short level) { // hàm getGroupsByLevel: lấy nhóm theo cấp (trả List<GrammarGroup>)
        // Cấp phải 1..6
        validateLevel(level); // → GrammarGroupService.validateLevel() dòng 233

        return grammarGroupRepository // trả grammarGroupRepository
                .findByLevelOrderByGroupNoAsc(level); // gọi tiếp findByLevelOrderByGroupNoAsc()
    }

    // ===== NHÓM ĐANG HIỂN THỊ CỦA 1 CẤP =====
    // Các nhóm đang hiển thị (ACTIVE) của một cấp TOPIK, theo số thứ tự nhóm.
    // [Luồng] Gọi từ: TheoryController.theory() dòng 170
    @Transactional(readOnly = true)
    public List<GrammarGroup> getActiveGroupsByLevel(Short level) { // hàm getActiveGroupsByLevel: lấy đang hoạt động nhóm theo cấp (trả List<GrammarGroup>)
        validateLevel(level); // gọi hàm validateLevel() → GrammarGroupService.validateLevel() dòng 233
        return grammarGroupRepository.findByLevelAndStatusOrderByGroupNoAsc(level, "ACTIVE"); // trả kết quả của grammarGroupRepository.findByLevelAndStatusOrderByGroupNoAsc() → GrammarGroupRepository.findByLevelAndStatusOrderByGroupNoAsc() dòng 22
    }

    // ===== MỌI NHÓM ĐANG HIỂN THỊ =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<GrammarGroup> getActiveGroups() { // hàm getActiveGroups: lấy đang hoạt động nhóm (trả List<GrammarGroup>)
        return grammarGroupRepository.findAllByOrderByLevelAscGroupNoAsc().stream() // trả kết quả của grammarGroupRepository.findAllByOrderByLevelAscGroupNoAsc() → GrammarGroupRepository.findAllByOrderByLevelAscGroupNoAsc() dòng 26
                .filter(g -> "ACTIVE".equalsIgnoreCase(g.getStatus())) // lọc phần tử
                .toList(); // ra danh sách
    }

    // ===== THÊM / SỬA NHÓM =====
    // Gọi từ ContentPortalController.saveGrammarGroup(); form.id rỗng = tạo mới
    @Transactional
    public GrammarGroup saveGroup(GrammarGroupForm form) { // hàm saveGroup: lưu nhóm (trả GrammarGroup)
        // Kiểm tra form (validateForm bên dưới)
        validateForm(form); // → GrammarGroupService.validateForm() dòng 194

        // Cấp
        Short level = form.getLevel();
        // Tên (cắt khoảng trắng)
        String name = form.getNameVi().trim();
        // Các nhóm cùng cấp
        List<GrammarGroup> sameLevel = grammarGroupRepository.findByLevelOrderByGroupNoAsc(level); // → GrammarGroupRepository.findByLevelOrderByGroupNoAsc() dòng 19

        // Chỉ chống trùng tên trong cùng cấp TOPIK; cấp khác được phép trùng tên.
        boolean duplicateName = sameLevel.stream().anyMatch(g ->
                !g.getId().equals(form.getId()) // tiếp câu lệnh của dòng trên
                        && g.getNameVi() != null // tiếp biểu thức của dòng trên
                        && g.getNameVi().trim().equalsIgnoreCase(name)); // tiếp biểu thức của dòng trên
        if (duplicateName) { // nếu duplicateName
            throw new IllegalArgumentException( // báo lỗi
                    "Tên dạng/nhóm \"" + name + "\" đã tồn tại trong TOPIK " + level + "."); // tiếp chuỗi của dòng trên
        }

        // Nhóm sẽ lưu
        GrammarGroup group;

        if (form.getId() == null) { // nếu form.getId() chưa có
            // Tạo mới: gán cấp và số nhóm nhỏ nhất còn trống (nextFreeGroupNo bên dưới)
            group = new GrammarGroup();
            group.setLevel(level); // gọi group.setLevel()
            group.setGroupNo(nextFreeGroupNo(sameLevel)); // gọi group.setGroupNo() → GrammarGroupService.nextFreeGroupNo() dòng 215
        } else { // trường hợp còn lại
            // Sửa: đọc nhóm cũ
            group = grammarGroupRepository.findById(form.getId())
                    .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                            "Không tìm thấy nhóm ngữ pháp." // tiếp chuỗi của dòng trên
                    ));
            // Không cho đổi cấp
            if (!level.equals(group.getLevel())) {
                throw new IllegalArgumentException("Không thể đổi cấp TOPIK của dạng/nhóm."); // báo lỗi: Không thể đổi cấp TOPIK của dạng/nhóm.
            }
        }

        // Gán tên
        group.setNameVi(name);
        // Chưa có trạng thái -> ACTIVE
        if (group.getStatus() == null || group.getStatus().isBlank()) {
            group.setStatus("ACTIVE"); // gọi group.setStatus()
        }
        // INSERT/UPDATE rồi ghi ngay xuống DB
        GrammarGroup saved = grammarGroupRepository.save(group);
        grammarGroupRepository.flush(); // gọi grammarGroupRepository.flush()
        // Báo SSE "GRAMMAR_GROUP_CHANGED" cho các tab khác
        broadcast("GRAMMAR_GROUP_CHANGED", Map.of( // → GrammarGroupService.broadcast() dòng 166
                "actionType", form.getId() == null ? "CREATE" : "UPDATE", // tiếp chuỗi của dòng trên
                "id", saved.getId(), "level", saved.getLevel(), "groupNo", saved.getGroupNo(), // tiếp chuỗi của dòng trên
                "name", saved.getNameVi(), "active", "ACTIVE".equalsIgnoreCase(saved.getStatus()))); // tiếp chuỗi của dòng trên
        return saved; // trả saved
    }

    // ===== ẨN / HIỆN NHÓM =====
    // Ẩn (HIDDEN) hoặc hiện (ACTIVE) một nhóm ngữ pháp. Gọi từ ContentPortalController.toggleGrammarGroup()
    @Transactional
    public GrammarGroup toggleStatus(Integer id, boolean active) { // hàm toggleStatus: bật/tắt trạng thái (trả GrammarGroup)
        // Đọc nhóm (getGroupById bên dưới)
        GrammarGroup group = getGroupById(id); // → GrammarGroupService.getGroupById() dòng 244
        // Đặt trạng thái mới
        group.setStatus(active ? "ACTIVE" : "HIDDEN");
        GrammarGroup saved = grammarGroupRepository.save(group); // saved = kết quả grammarGroupRepository.save()
        grammarGroupRepository.flush(); // gọi grammarGroupRepository.flush()
        // Báo SSE
        broadcast("GRAMMAR_GROUP_CHANGED", Map.of( // → GrammarGroupService.broadcast() dòng 166
                "actionType", "TOGGLE", "id", saved.getId(), "level", saved.getLevel(), // tiếp chuỗi của dòng trên
                "name", saved.getNameVi(), "active", active)); // tiếp chuỗi của dòng trên
        return saved; // trả saved
    }

    // Gửi sự kiện đồng bộ real-time qua kênh SSE dùng chung của VocabularySyncService.
    // Hàm phụ: gửi sự kiện qua VocabularySyncService.broadcast() nếu có
    // [Luồng] Gọi từ: GrammarGroupService.saveGroup() dòng 140, GrammarGroupService.toggleStatus() dòng 158
    private void broadcast(String action, Map<String, Object> payload) {
        if (syncService != null) syncService.broadcast(action, payload); // nếu syncService có giá trị → VocabularySyncService.broadcast() dòng 80
    }

    // ===== XÓA NHÓM =====
    // Xóa nhóm theo ID. Gọi từ ContentPortalController.deleteGrammarType()
    @Transactional
    public void deleteGroup(Integer id) { // hàm deleteGroup: xóa nhóm
        // Đọc nhóm
        GrammarGroup group = grammarGroupRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                        "Không tìm thấy nhóm ngữ pháp." // tiếp chuỗi của dòng trên
                ));

        // Nếu nhóm đang có ngữ pháp, khóa ngoại sẽ ngăn việc xóa.
        if (group.getGrammars() != null
                && !group.getGrammars().isEmpty()) { // tiếp biểu thức của dòng trên
            throw new IllegalStateException( // báo lỗi
                    "Không thể xóa nhóm đang chứa ngữ pháp." // tiếp chuỗi của dòng trên
            );
        }

        // DELETE
        grammarGroupRepository.delete(group);
    }

    // Hàm phụ: kiểm tra form (bắt buộc, cấp 1..6, tên ≤ 100 ký tự)
    // [Luồng] Gọi từ: GrammarGroupService.saveGroup() dòng 91
    private void validateForm(GrammarGroupForm form) {
        if (form == null) { // nếu form chưa có
            throw new IllegalArgumentException( // báo lỗi
                    "Dữ liệu nhóm ngữ pháp không được để trống." // tiếp chuỗi của dòng trên
            );
        }

        validateLevel(form.getLevel()); // gọi form.getLevel() → GrammarGroupService.validateLevel() dòng 233

        if (form.getNameVi() == null // nếu form.getNameVi() chưa có
                || form.getNameVi().isBlank() // tiếp biểu thức của dòng trên
                || form.getNameVi().trim().length() > 100) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Tên nhóm không được để trống và tối đa 100 ký tự." // tiếp chuỗi của dòng trên
            );
        }
    }

    // Số nhóm không còn nhập tay: lấy số nhỏ nhất còn trống. DB giới hạn 1..14 (CK_grammar_groups_no)
    // và duy nhất theo (level, group_no) (UQ_grammar_groups).
    // [Luồng] Gọi từ: GrammarGroupService.saveGroup() dòng 117
    private static short nextFreeGroupNo(List<GrammarGroup> sameLevel) {
        // Các số đã dùng
        java.util.Set<Short> used = new java.util.HashSet<>();
        sameLevel.forEach(g -> used.add(g.getGroupNo())); // gọi sameLevel.forEach()
        // Số đầu tiên chưa dùng trong 1..14
        for (short no = 1; no <= MAX_GROUP_NO; no++) {
            if (!used.contains(no)) return no; // nếu !used.contains(no) -> dừng, trả kết quả
        }
        // Đã đủ 14 nhóm
        throw new IllegalArgumentException(
                "Mỗi cấp TOPIK chỉ có tối đa " + MAX_GROUP_NO + " dạng/nhóm ngữ pháp."); // tiếp chuỗi của dòng trên
    }

    // Số nhóm tối đa mỗi cấp
    private static final short MAX_GROUP_NO = 14;

    // Hàm phụ: cấp phải trong 1..6
    // [Luồng] Gọi từ: GrammarGroupService.getGroupsByLevel() dòng 62, GrammarGroupService.getActiveGroupsByLevel() dòng 73, GrammarGroupService.validateForm() dòng 201
    private void validateLevel(Short level) {
        if (level == null || level < 1 || level > 6) { // nếu level chưa có hoặc level < 1 hoặc level > 6
            throw new IllegalArgumentException( // báo lỗi
                    "Cấp TOPIK phải nằm trong khoảng 1 đến 6." // tiếp chuỗi của dòng trên
            );
        }
    }
    // ===== CHI TIẾT NHÓM THEO ID =====
    // Lấy chi tiết nhóm ngữ pháp theo ID (id không hợp lệ / không có -> IllegalArgumentException)
    // [Luồng] Gọi từ: GrammarGroupService.toggleStatus() dòng 152, ContentPortalController.deleteGrammarType() dòng 573, ContentPortalController.confirmGrammarImport() dòng 705, ContentPortalController.checkDeleteGrammarType() dòng 857, TheoryController.grammarListByGroup() dòng 436
    @Transactional(readOnly = true)
    public GrammarGroup getGroupById(Integer id) { // hàm getGroupById: lấy nhóm theo id (trả GrammarGroup)
        if (id == null || id <= 0) { // nếu id chưa có hoặc id <= 0
            throw new IllegalArgumentException("ID nhóm ngữ pháp không hợp lệ."); // báo lỗi: ID nhóm ngữ pháp không hợp lệ.
        }

        return grammarGroupRepository.findById(id) // trả kết quả của grammarGroupRepository.findById()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhóm ngữ pháp.")); // không có thì báo lỗi
    }
}
