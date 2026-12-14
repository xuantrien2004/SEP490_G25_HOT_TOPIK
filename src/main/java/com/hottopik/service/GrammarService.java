// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Form câu ví dụ
import com.hottopik.dto.GrammarExampleForm;
// Form mẫu ngữ pháp (id, cấp, nhóm, mẫu, dịch, nghĩa, giải thích, ghi chú, thường gặp, thứ tự, trạng thái, ví dụ)
import com.hottopik.dto.GrammarForm;
// Entity mẫu ngữ pháp (dbo.grammars)
import com.hottopik.entity.Grammar;
// Entity câu ví dụ
import com.hottopik.entity.GrammarExample;
// Entity nhóm ngữ pháp
import com.hottopik.entity.GrammarGroup;
// Repository nhóm ngữ pháp
import com.hottopik.repository.GrammarGroupRepository;
// Repository mẫu ngữ pháp
import com.hottopik.repository.GrammarRepository;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Danh sách có thể thêm phần tử
import java.util.ArrayList;
// Kiểu danh sách
import java.util.List;
// Quy tắc viết hoa không phụ thuộc ngôn ngữ máy
import java.util.Locale;
// Kiểu map key-value
import java.util.Map;
// Annotation tiêm phụ thuộc
import org.springframework.beans.factory.annotation.Autowired;
// Service đồng bộ thời gian thực (SSE)
import com.hottopik.service.VocabularySyncService;

// Service nghiệp vụ ngữ pháp: thêm / sửa / ẩn / xóa mẫu ngữ pháp (kèm ví dụ) và truy vấn cho trang lý thuyết của học viên.
// Dùng bởi ContentPortalController (Kho Ngữ pháp), GrammarExcelService, TheoryController (học viên)
@Service
public class GrammarService { // khai báo class GrammarService

    // Các trạng thái hợp lệ theo DB
    private static final List<String> ALLOWED_STATUSES =
            List.of("DRAFT", "ACTIVE", "HIDDEN"); // tiếp câu lệnh của dòng trên

    // Repository mẫu ngữ pháp
    private final GrammarRepository grammarRepository;
    // Repository nhóm ngữ pháp
    private final GrammarGroupRepository grammarGroupRepository;

    // Service SSE (không bắt buộc)
    @Autowired(required = false)
    private VocabularySyncService syncService; // service đồng bộ

    // Repository "Sổ ngữ pháp" của học viên (không bắt buộc)
    @Autowired(required = false)
    private com.hottopik.repository.UserSavedGrammarRepository savedGrammarRepository; // repo saved ngữ pháp

    // Constructor: Spring truyền repository vào
    // [Luồng] Constructor: Spring tự tạo bean GrammarService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public GrammarService(
            GrammarRepository grammarRepository, // grammarRepository = repo ngữ pháp
            GrammarGroupRepository grammarGroupRepository) { // grammarGroupRepository = repo ngữ pháp nhóm
        this.grammarRepository = grammarRepository; // gán grammarRepository do Spring truyền vào
        this.grammarGroupRepository = grammarGroupRepository; // gán grammarGroupRepository do Spring truyền vào
    }

    // ===== MỌI MẪU NGỮ PHÁP =====
    // Lấy toàn bộ ngữ pháp (dùng để đếm ở trang Content)
    // [Luồng] Gọi từ: GrammarService.searchGrammars() dòng 98, ContentManagementService.getTotalGrammarCount() dòng 38, ContentManagementService.getActiveGrammarCount() dòng 48, ContentManagementService.getInactiveGrammarCount() dòng 58, ContentPortalController.dashboard() dòng 164, ContentPortalController.grammarPage() dòng 358
    @Transactional(readOnly = true)
    public List<Grammar> getAllGrammars() { // hàm getAllGrammars: lấy tất cả Grammars (trả List<Grammar>)
        return grammarRepository.findAll(); // trả kết quả của grammarRepository.findAll()
    }

    // ===== CHI TIẾT 1 MẪU =====
    // id rỗng / không có -> IllegalArgumentException
    // [Luồng] Gọi từ: GrammarService.updateFrequent() dòng 294, GrammarService.updateStatus() dòng 317, GrammarService.deleteGrammar() dòng 330, ContentPortalController.toggleGrammar() dòng 506
    @Transactional(readOnly = true)
    public Grammar getGrammarById(Long id) { // hàm getGrammarById: lấy ngữ pháp theo id (trả Grammar)
        if (id == null) { // nếu id chưa có
            throw new IllegalArgumentException( // báo lỗi
                    "ID ngữ pháp không được để trống." // tiếp chuỗi của dòng trên
            );
        }

        return grammarRepository.findById(id) // trả kết quả của grammarRepository.findById()
                .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                        "Không tìm thấy ngữ pháp." // tiếp chuỗi của dòng trên
                ));
    }

    // ===== TÌM THEO MẪU HOẶC BẢN DỊCH =====
    // Từ khóa rỗng -> trả tất cả
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<Grammar> searchGrammars(String keyword) { // hàm searchGrammars: tìm kiếm Grammars (trả List<Grammar>)
        if (keyword == null || keyword.isBlank()) { // nếu keyword chưa có hoặc keyword trống
            return getAllGrammars(); // trả getAllGrammars() → GrammarService.getAllGrammars() dòng 71
        }

        return grammarRepository.searchByKeyword(keyword.trim()); // trả kết quả của grammarRepository.searchByKeyword() → GrammarRepository.searchByKeyword() dòng 42
    }

    // ===== LỌC THEO CẤP, NHÓM, TRẠNG THÁI, TỪ KHÓA =====
    // Mọi tham số đều tùy chọn (null = không lọc); gọi GrammarRepository.filterGrammars()
    // [Luồng] Gọi từ: GrammarService.getGrammarsByLevelAndStatus() dòng 540, ContentManagementService.getGrammarLevelSummaries() dòng 92
    @Transactional(readOnly = true)
    public List<Grammar> filterGrammars( // hàm filterGrammars: filter Grammars (trả List<Grammar>)
            Short level, // level = cấp TOPIK
            Integer groupId, // groupId = id nhóm
            String status, // status = trạng thái
            String keyword) { // keyword = keyword

        // Cấp TOPIK không bắt buộc khi lọc.
        validateOptionalLevelIfPresent(level); // → GrammarService.validateOptionalLevelIfPresent() dòng 468

        // Id nhóm phải dương
        if (groupId != null && groupId <= 0) {
            throw new IllegalArgumentException( // báo lỗi
                    "Nhóm ngữ pháp không hợp lệ." // tiếp chuỗi của dòng trên
            );
        }

        // Trạng thái: chuẩn hóa + kiểm tra; rỗng -> null
        if (status != null && !status.isBlank()) {
            status = normalizeStatus(status); // cập nhật status → GrammarService.normalizeStatus() dòng 478
            validateStatus(status); // gọi hàm validateStatus() → GrammarService.validateStatus() dòng 490
        } else { // trường hợp còn lại
            status = null; // cập nhật status
        }

        // Từ khóa: cắt khoảng trắng; rỗng -> null
        if (keyword != null) {
            keyword = keyword.trim(); // cập nhật keyword

            if (keyword.isBlank()) { // nếu keyword trống
                keyword = null; // cập nhật keyword
            }
        }

        return grammarRepository.filterGrammars( // trả kết quả của grammarRepository.filterGrammars() → GrammarRepository.filterGrammars() dòng 60
                level, // tiếp câu lệnh của dòng trên
                groupId, // tiếp câu lệnh của dòng trên
                status, // tiếp câu lệnh của dòng trên
                keyword // tiếp câu lệnh của dòng trên
        );
    }

    // ===== MẪU THEO NHÓM =====
    // Nhóm phải tồn tại; sắp theo thứ tự rồi id
    // [Luồng] Gọi từ: ContentManagementService.getGrammarTypesForLevel() dòng 111, ContentPortalController.grammarPage() dòng 388, ContentPortalController.checkDeleteGrammarType() dòng 871
    @Transactional(readOnly = true)
    public List<Grammar> getGrammarsByGroup(Integer groupId) { // hàm getGrammarsByGroup: lấy Grammars theo nhóm (trả List<Grammar>)
        if (groupId == null || groupId <= 0) { // nếu groupId chưa có hoặc groupId <= 0
            throw new IllegalArgumentException( // báo lỗi
                    "ID nhóm ngữ pháp không hợp lệ." // tiếp chuỗi của dòng trên
            );
        }

        if (!grammarGroupRepository.existsById(groupId)) { // nếu !grammarGroupRepository.existsById(groupId)
            throw new IllegalArgumentException( // báo lỗi
                    "Không tìm thấy nhóm ngữ pháp." // tiếp chuỗi của dòng trên
            );
        }

        return grammarRepository // trả grammarRepository
                .findByGrammarGroup_IdOrderBySortOrderAscIdAsc(groupId); // gọi tiếp findByGrammarGroup_IdOrderBySortOrderAs…
    }

    // ===== THÊM / SỬA MẪU NGỮ PHÁP KÈM VÍ DỤ =====
    // Gọi từ ContentPortalController.saveGrammar() và updateGrammar() bên dưới; form.id rỗng = thêm mới
    @Transactional
    public Grammar saveGrammar(GrammarForm form) { // hàm saveGrammar: lưu ngữ pháp (trả Grammar)
        // Kiểm tra form (validateForm bên dưới)
        validateForm(form); // → GrammarService.validateForm() dòng 342

        // Đọc nhóm
        GrammarGroup group = grammarGroupRepository
                .findById(form.getGroupId()) // gọi tiếp findById()
                .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                        "Nhóm ngữ pháp không tồn tại." // tiếp chuỗi của dòng trên
                ));

        // Cấp của mẫu phải trùng cấp của nhóm
        if (!group.getLevel().equals(form.getLevel())) {
            throw new IllegalArgumentException( // báo lỗi
                    "Cấp TOPIK của ngữ pháp phải trùng với " // tiếp chuỗi của dòng trên
                            + "cấp TOPIK của nhóm." // tiếp biểu thức của dòng trên
            );
        }

        // Mẫu sẽ lưu
        Grammar grammar;

        if (form.getId() == null) { // nếu form.getId() chưa có
            // Thêm mới
            grammar = new Grammar();
        } else { // trường hợp còn lại
            // Sửa -> đọc mẫu cũ
            grammar = grammarRepository.findById(form.getId())
                    .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                            "Không tìm thấy ngữ pháp cần cập nhật." // tiếp chuỗi của dòng trên
                    ));
        }

        // Gán các trường từ form (trường rỗng -> null qua trimToNull)
        grammar.setGrammarGroup(group);
        grammar.setLevel(form.getLevel()); // gọi grammar.setLevel()
        grammar.setPattern(form.getPattern().trim()); // gọi grammar.setPattern()
        grammar.setTranslation(form.getTranslation().trim()); // gọi grammar.setTranslation()
        grammar.setMeaning(trimToNull(form.getMeaning())); // gọi grammar.setMeaning() → GrammarService.trimToNull() dòng 501
        grammar.setExplanation(trimToNull(form.getExplanation())); // gọi grammar.setExplanation() → GrammarService.trimToNull() dòng 501
        grammar.setNotes(trimToNull(form.getNotes())); // gọi grammar.setNotes() → GrammarService.trimToNull() dòng 501

        // Cờ "thường gặp"
        grammar.setIsFrequent(
                Boolean.TRUE.equals(form.getIsFrequent()) // tiếp câu lệnh của dòng trên
        );

        // Thứ tự (không có -> 0)
        grammar.setSortOrder(
                form.getSortOrder() != null // vòng lặp theo chỉ số
                        ? form.getSortOrder() // tiếp biểu thức của dòng trên
                        : (short) 0 // tiếp biểu thức của dòng trên
        );

        // Trạng thái viết hoa
        grammar.setStatus(normalizeStatus(form.getStatus())); // → GrammarService.normalizeStatus() dòng 478

        // Chuẩn bị danh sách câu ví dụ sau khi cập nhật.
        List<GrammarExample> updatedExamples = new ArrayList<>();

        if (form.getExamples() != null) { // nếu form.getExamples() có giá trị
            for (GrammarExampleForm exampleForm : form.getExamples()) { // duyệt từng exampleForm trong form.getExamples(
                // Kiểm tra từng câu ví dụ
                validateExample(exampleForm); // → GrammarService.validateExample() dòng 422

                GrammarExample example; // khai báo biến example

                if (exampleForm.getId() == null) { // nếu exampleForm.getId() chưa có
                    // Câu ví dụ mới
                    example = new GrammarExample();
                } else { // trường hợp còn lại
                    // Chỉ được sửa câu ví dụ thuộc ngữ pháp hiện tại.
                    example = grammar.getExamples().stream()
                            .filter(item -> item.getId() != null // lọc phần tử
                                    && item.getId().equals( // tiếp biểu thức của dòng trên
                                    exampleForm.getId() // tiếp câu lệnh của dòng trên
                            ))
                            .findFirst() // lấy phần tử đầu tiên
                            .orElseThrow(() -> // không có thì báo lỗi
                                    new IllegalArgumentException( // tạo mới IllegalArgumentException
                                            "Câu ví dụ không thuộc " // tiếp chuỗi của dòng trên
                                                    + "ngữ pháp này." // tiếp biểu thức của dòng trên
                                    )
                            );
                }

                // Gán mẫu, câu Hàn, câu Việt, thứ tự
                example.setGrammar(grammar);
                example.setSentenceKo( // gọi example.setSentenceKo()
                        exampleForm.getSentenceKo().trim() // tiếp câu lệnh của dòng trên
                );
                example.setSentenceVi( // gọi example.setSentenceVi()
                        exampleForm.getSentenceVi().trim() // tiếp câu lệnh của dòng trên
                );
                example.setSortOrder( // gọi example.setSortOrder()
                        exampleForm.getSortOrder() != null // tiếp câu lệnh của dòng trên
                                ? exampleForm.getSortOrder() // tiếp biểu thức của dòng trên
                                : (short) 0 // tiếp biểu thức của dòng trên
                );

                updatedExamples.add(example); // gọi updatedExamples.add()
            }
        }

        // Đồng bộ hai chiều với quan hệ trong entity Grammar.
        // Các câu cũ không còn trong danh sách sẽ bị loại bỏ.
        grammar.setExamples(updatedExamples);

        // INSERT/UPDATE mẫu + ví dụ, ghi ngay xuống DB
        Grammar saved = grammarRepository.save(grammar);
        grammarRepository.flush(); // gọi grammarRepository.flush()
        // Báo SSE "GRAMMAR_CHANGED"
        broadcast("GRAMMAR_CHANGED", Map.of("actionType", "SAVE", "id", saved.getId(), // → GrammarService.broadcast() dòng 305
                "groupId", saved.getGrammarGroup().getId(), "status", saved.getStatus())); // tiếp chuỗi của dòng trên
        return saved; // trả saved
    }

    // ===== ĐÁNH DẤU / BỎ ĐÁNH DẤU "THƯỜNG GẶP" =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional
    public Grammar updateFrequent(Long id, boolean frequent) { // hàm updateFrequent: cập nhật Frequent (trả Grammar)
        Grammar grammar = getGrammarById(id); // grammar = getGrammarById(id) → GrammarService.getGrammarById() dòng 79
        grammar.setIsFrequent(frequent); // gọi grammar.setIsFrequent()

        Grammar saved = grammarRepository.save(grammar); // saved = kết quả grammarRepository.save()
        grammarRepository.flush(); // gọi grammarRepository.flush()
        broadcast("GRAMMAR_CHANGED", Map.of("actionType", "TOGGLE", "id", saved.getId(), "status", saved.getStatus())); // gọi saved.getId() → GrammarService.broadcast() dòng 305
        return saved; // trả saved
    }

    // Gửi sự kiện đồng bộ real-time qua kênh SSE dùng chung của VocabularySyncService.
    // Hàm phụ: gửi sự kiện qua VocabularySyncService.broadcast() nếu có
    // [Luồng] Gọi từ: GrammarService.saveGrammar() dòng 285, GrammarService.updateFrequent() dòng 299, GrammarService.updateStatus() dòng 322
    private void broadcast(String action, Map<String, Object> payload) {
        if (syncService != null) syncService.broadcast(action, payload); // nếu syncService có giá trị → VocabularySyncService.broadcast() dòng 80
    }

    // ===== ĐỔI TRẠNG THÁI MẪU =====
    // Gọi từ ContentPortalController.toggleGrammar() (ACTIVE <-> HIDDEN)
    @Transactional
    public Grammar updateStatus(Long id, String status) { // hàm updateStatus: cập nhật trạng thái (trả Grammar)
        // Chuẩn hóa + kiểm tra trạng thái
        String normalizedStatus = normalizeStatus(status); // → GrammarService.normalizeStatus() dòng 478
        validateStatus(normalizedStatus); // gọi hàm validateStatus() → GrammarService.validateStatus() dòng 490

        Grammar grammar = getGrammarById(id); // grammar = getGrammarById(id) → GrammarService.getGrammarById() dòng 79
        grammar.setStatus(normalizedStatus); // gọi grammar.setStatus()

        Grammar saved = grammarRepository.save(grammar); // saved = kết quả grammarRepository.save()
        grammarRepository.flush(); // gọi grammarRepository.flush()
        broadcast("GRAMMAR_CHANGED", Map.of("actionType", "TOGGLE", "id", saved.getId(), "status", saved.getStatus())); // gọi saved.getId() → GrammarService.broadcast() dòng 305
        return saved; // trả saved
    }

    // ===== XÓA MẪU =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional
    public void deleteGrammar(Long id) { // hàm deleteGrammar: xóa ngữ pháp
        Grammar grammar = getGrammarById(id); // grammar = getGrammarById(id) → GrammarService.getGrammarById() dòng 79

        // Nếu question_options đang tham chiếu đến ngữ pháp này,
        // khóa ngoại trong SQL Server có thể ngăn việc xóa.
        // Xóa các bản lưu "Sổ ngữ pháp" của học viên trước để khóa ngoại user_saved_grammars không chặn.
        if (savedGrammarRepository != null) savedGrammarRepository.deleteByGrammarId(id); // → UserSavedGrammarRepository.deleteByGrammarId() dòng 38
        grammarRepository.delete(grammar); // gọi grammarRepository.delete()
    }

    // Hàm phụ: kiểm tra dữ liệu ngữ pháp (cấp, nhóm, mẫu ≤100, dịch ≤200, nghĩa ≤1000, ghi chú ≤4000,
    // thứ tự ≥0, trạng thái hợp lệ (mặc định DRAFT), từng ví dụ)
    // [Luồng] Gọi từ: GrammarService.saveGrammar() dòng 175
    private void validateForm(GrammarForm form) {
        if (form == null) { // nếu form chưa có
            throw new IllegalArgumentException( // báo lỗi
                    "Dữ liệu ngữ pháp không được để trống." // tiếp chuỗi của dòng trên
            );
        }

        // Khi thêm hoặc sửa, cấp TOPIK là bắt buộc.
        validateRequiredLevel(form.getLevel()); // → GrammarService.validateRequiredLevel() dòng 458

        // Nhóm bắt buộc
        if (form.getGroupId() == null || form.getGroupId() <= 0) {
            throw new IllegalArgumentException( // báo lỗi
                    "Vui lòng chọn nhóm ngữ pháp hợp lệ." // tiếp chuỗi của dòng trên
            );
        }

        // Mẫu ngữ pháp bắt buộc, ≤ 100
        if (form.getPattern() == null
                || form.getPattern().isBlank() // tiếp biểu thức của dòng trên
                || form.getPattern().trim().length() > 100) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Mẫu ngữ pháp không được để trống, " // tiếp chuỗi của dòng trên
                            + "tối đa 100 ký tự." // tiếp biểu thức của dòng trên
            );
        }

        // Bản dịch bắt buộc, ≤ 200
        if (form.getTranslation() == null
                || form.getTranslation().isBlank() // tiếp biểu thức của dòng trên
                || form.getTranslation().trim().length() > 200) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Bản dịch không được để trống, " // tiếp chuỗi của dòng trên
                            + "tối đa 200 ký tự." // tiếp biểu thức của dòng trên
            );
        }

        // Ý nghĩa ≤ 1000
        if (form.getMeaning() != null
                && form.getMeaning().length() > 1000) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Ý nghĩa không được vượt quá 1000 ký tự." // tiếp chuỗi của dòng trên
            );
        }

        // Ghi chú ≤ 4000
        if (form.getNotes() != null
                && form.getNotes().length() > 4000) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Ghi chú không được vượt quá 4000 ký tự." // tiếp chuỗi của dòng trên
            );
        }

        // Thứ tự không âm
        if (form.getSortOrder() != null
                && form.getSortOrder() < 0) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Thứ tự sắp xếp không được âm." // tiếp chuỗi của dòng trên
            );
        }

        // Không có trạng thái -> DRAFT
        if (form.getStatus() == null || form.getStatus().isBlank()) {
            form.setStatus("DRAFT"); // vòng lặp theo chỉ số
        }

        // Chuẩn hóa + kiểm tra trạng thái
        form.setStatus(normalizeStatus(form.getStatus())); // → GrammarService.normalizeStatus() dòng 478
        validateStatus(form.getStatus()); // gọi form.getStatus() → GrammarService.validateStatus() dòng 490

        // Kiểm tra từng ví dụ
        if (form.getExamples() != null) {
            for (GrammarExampleForm example : form.getExamples()) { // duyệt từng example trong form.getExamples(
                validateExample(example); // gọi hàm validateExample() → GrammarService.validateExample() dòng 422
            }
        }
    }

    // Hàm phụ: kiểm tra câu ví dụ (câu Hàn/Việt bắt buộc ≤ 500, thứ tự 0..255)
    // [Luồng] Gọi từ: GrammarService.saveGrammar() dòng 236, GrammarService.validateForm() dòng 415
    private void validateExample(GrammarExampleForm form) {
        if (form == null) { // nếu form chưa có
            throw new IllegalArgumentException( // báo lỗi
                    "Dữ liệu câu ví dụ không hợp lệ." // tiếp chuỗi của dòng trên
            );
        }

        if (form.getSentenceKo() == null // nếu form.getSentenceKo() chưa có
                || form.getSentenceKo().isBlank() // tiếp biểu thức của dòng trên
                || form.getSentenceKo().trim().length() > 500) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Câu tiếng Hàn không được để trống, " // tiếp chuỗi của dòng trên
                            + "tối đa 500 ký tự." // tiếp biểu thức của dòng trên
            );
        }

        if (form.getSentenceVi() == null // nếu form.getSentenceVi() chưa có
                || form.getSentenceVi().isBlank() // tiếp biểu thức của dòng trên
                || form.getSentenceVi().trim().length() > 500) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Câu tiếng Việt không được để trống, " // tiếp chuỗi của dòng trên
                            + "tối đa 500 ký tự." // tiếp biểu thức của dòng trên
            );
        }

        if (form.getSortOrder() != null // nếu form.getSortOrder() có giá trị
                && (form.getSortOrder() < 0 // tiếp biểu thức của dòng trên
                || form.getSortOrder() > 255)) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Thứ tự câu ví dụ phải nằm trong khoảng 0 đến 255." // tiếp chuỗi của dòng trên
            );
        }
    }

    // Hàm phụ: cấp TOPIK bắt buộc trong 1..6
    // [Luồng] Gọi từ: GrammarService.validateForm() dòng 350
    private void validateRequiredLevel(Short level) {
        if (level == null || level < 1 || level > 6) { // nếu level chưa có hoặc level < 1 hoặc level > 6
            throw new IllegalArgumentException( // báo lỗi
                    "Cấp TOPIK phải nằm trong khoảng 1 đến 6." // tiếp chuỗi của dòng trên
            );
        }
    }

    // Hàm phụ: cấp TOPIK tùy chọn khi lọc (có thì phải 1..6)
    // [Luồng] Gọi từ: GrammarService.filterGrammars() dòng 115
    private void validateOptionalLevelIfPresent(Short level) {
        if (level != null && (level < 1 || level > 6)) { // nếu level có giá trị và (level < 1 hoặc level > 6)
            throw new IllegalArgumentException( // báo lỗi
                    "Cấp TOPIK phải nằm trong khoảng 1 đến 6." // tiếp chuỗi của dòng trên
            );
        }
    }

    // Hàm phụ: chuẩn hóa trạng thái (cắt khoảng trắng, viết hoa); rỗng -> lỗi
    // [Luồng] Gọi từ: GrammarService.filterGrammars() dòng 126, GrammarService.saveGrammar() dòng 228, GrammarService.updateStatus() dòng 314, GrammarService.validateForm() dòng 409, GrammarService.getGrammarsByGroupIdAndStatusWithExamples() dòng 585
    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) { // nếu status chưa có hoặc status trống
            throw new IllegalArgumentException( // báo lỗi
                    "Trạng thái ngữ pháp không được để trống." // tiếp chuỗi của dòng trên
            );
        }

        return status.trim().toUpperCase(Locale.ROOT); // trả kết quả của status.trim()
    }

    // Hàm phụ: chỉ cho phép ba trạng thái theo database
    // [Luồng] Gọi từ: GrammarService.filterGrammars() dòng 127, GrammarService.updateStatus() dòng 315, GrammarService.validateForm() dòng 410
    private void validateStatus(String status) {
        if (status == null // nếu status chưa có
                || !ALLOWED_STATUSES.contains(status)) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Trạng thái chỉ được là DRAFT, ACTIVE hoặc HIDDEN." // tiếp chuỗi của dòng trên
            );
        }
    }

    // Hàm phụ: chuỗi rỗng -> null, ngược lại cắt khoảng trắng
    // [Luồng] Gọi từ: GrammarService.saveGrammar() dòng 211, 212, 213
    private String trimToNull(String value) {
        if (value == null || value.isBlank()) { // nếu value chưa có hoặc value trống
            return null; // trả null
        }

        return value.trim(); // trả kết quả của value.trim()
    }

    // ===== CẬP NHẬT MẪU =====
    // Cập nhật ngữ pháp (gọi trực tiếp saveGrammar để xử lý đồng bộ cả ví dụ); bắt buộc có id
    // [Luồng] Gọi từ: ContentPortalController.updateGrammar() dòng 1275
    @Transactional
    public void updateGrammar(GrammarForm form) { // hàm updateGrammar: cập nhật ngữ pháp
        if (form.getId() == null) { // nếu form.getId() chưa có
            throw new IllegalArgumentException("ID ngữ pháp không được để trống khi cập nhật."); // báo lỗi: ID ngữ pháp không được để trống khi cập nhật.
        }
        saveGrammar(form); // gọi hàm saveGrammar() → GrammarService.saveGrammar() dòng 173
    }

    // ===== MẪU THEO ID NHÓM (KHÔNG BÁO LỖI) =====
    // Phục vụ hiển thị "Ngữ pháp cùng nhóm"; id sai -> rỗng
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<Grammar> getGrammarsByGroupId(Integer groupId) { // hàm getGrammarsByGroupId: lấy Grammars theo nhóm id (trả List<Grammar>)
        if (groupId == null || groupId <= 0) { // nếu groupId chưa có hoặc groupId <= 0
            return new ArrayList<>(); // trả new ArrayList<>()
        }

        return grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(groupId); // trả kết quả của grammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() → GrammarRepository.findByGrammarGroup_IdOrderBySortOrderAscIdAsc() dòng 18
    }

    // ===== MẪU THEO CẤP + TRẠNG THÁI =====
    // Phục vụ hiển thị liên quan khi chưa phân nhóm; cấp sai -> rỗng
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<Grammar> getGrammarsByLevelAndStatus(Short level, String status) { // hàm getGrammarsByLevelAndStatus: lấy Grammars theo cấp And trạng thái (trả List<Grammar>)
        if (level == null || level < 1 || level > 6) { // nếu level chưa có hoặc level < 1 hoặc level > 6
            return new ArrayList<>(); // trả new ArrayList<>()
        }
        return filterGrammars(level, null, status, null); // trả filterGrammars(level, null, status, null) → GrammarService.filterGrammars() dòng 108
    }

    // ===== MẪU ACTIVE CỦA NHÓM KÈM VÍ DỤ (HỌC VIÊN) =====
    // [Luồng] Gọi từ: TheoryController.grammarDetail() dòng 407, TheoryController.grammarListByGroup() dòng 456
    @Transactional(readOnly = true)
    public List<Grammar> getActiveGrammarsByGroupIdWithExamples(Integer groupId) { // hàm getActiveGrammarsByGroupIdWithExamples: lấy đang hoạt động Grammars theo nhóm id kèm ví dụ (trả List<Grammar>)
        return grammarRepository.findActiveByGrammarGroupIdWithExamples(groupId, "ACTIVE"); // trả kết quả của grammarRepository.findActiveByGrammarGroupIdWithExamples() → GrammarRepository.findActiveByGrammarGroupIdWithExamples() dòng 83
    }

    // ===== CHI TIẾT MẪU CHO HỌC VIÊN =====
    // Chỉ trả về khi cả mẫu ngữ pháp và nhóm của nó đang ACTIVE (nhóm bị ẩn thì mẫu cũng ẩn theo).
    // [Luồng] Gọi từ: TheoryController.grammarDetail() dòng 395
    @Transactional(readOnly = true)
    public java.util.Optional<Grammar> getActiveGrammarDetail(Long id) { // hàm getActiveGrammarDetail: lấy đang hoạt động ngữ pháp chi tiết (trả java.util.Optional<Grammar>)
        if (id == null) return java.util.Optional.empty(); // nếu id chưa có -> dừng, trả kết quả
        return grammarRepository.findDetailById(id) // trả kết quả của grammarRepository.findDetailById() → GrammarRepository.findDetailById() dòng 95
                .filter(g -> "ACTIVE".equalsIgnoreCase(g.getStatus())) // lọc phần tử
                .filter(g -> g.getGrammarGroup() != null && "ACTIVE".equalsIgnoreCase(g.getGrammarGroup().getStatus())); // lọc phần tử
    }

    // ===== MẪU ACTIVE THEO CẤP (TRANG LÝ THUYẾT) =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<Grammar> getActiveGrammarsByLevel(Short level) { // hàm getActiveGrammarsByLevel: lấy đang hoạt động Grammars theo cấp (trả List<Grammar>)
        return grammarRepository.findActiveByLevelAndStatus(level, "ACTIVE"); // trả kết quả của grammarRepository.findActiveByLevelAndStatus() → GrammarRepository.findActiveByLevelAndStatus() dòng 90
    }

    // ===== MẪU CỦA NHÓM KÈM VÍ DỤ (FETCH JOIN, CONTENT MANAGER) =====
    // Gọi từ ContentPortalController.grammarPage() tầng 3
    @Transactional(readOnly = true)
    public List<Grammar> getGrammarsByGroupIdWithExamples(Integer groupId) { // hàm getGrammarsByGroupIdWithExamples: lấy Grammars theo nhóm id kèm ví dụ (trả List<Grammar>)
        if (groupId == null || groupId <= 0) { // nếu groupId chưa có hoặc groupId <= 0
            return new ArrayList<>(); // trả new ArrayList<>()
        }
        return grammarRepository.findByGrammarGroupIdWithExamples(groupId); // trả kết quả của grammarRepository.findByGrammarGroupIdWithExamples() → GrammarRepository.findByGrammarGroupIdWithExamples() dòng 75
    }

    // ===== MẪU CỦA NHÓM THEO TRẠNG THÁI KÈM VÍ DỤ (FETCH JOIN) =====
    // [Luồng] Gọi từ: ContentPortalController.grammarPage() dòng 420
    @Transactional(readOnly = true)
    public List<Grammar> getGrammarsByGroupIdAndStatusWithExamples(Integer groupId, String status) { // hàm getGrammarsByGroupIdAndStatusWithExamples: lấy Grammars theo nhóm id And trạng thái kèm ví dụ (trả List<Grammar>)
        if (groupId == null || groupId <= 0) { // nếu groupId chưa có hoặc groupId <= 0
            return new ArrayList<>(); // trả new ArrayList<>()
        }
        String normalizedStatus = normalizeStatus(status); // normalizedStatus = normalizeStatus(status) → GrammarService.normalizeStatus() dòng 478
        return grammarRepository.findByGrammarGroupIdAndStatusWithExamples(groupId, normalizedStatus); // trả kết quả của grammarRepository.findByGrammarGroupIdAndStatusWithExamples() → GrammarRepository.findByGrammarGroupIdAndStatusWithExamples() dòng 79
    }
}
