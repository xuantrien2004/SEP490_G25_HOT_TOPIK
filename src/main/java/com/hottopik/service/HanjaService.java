// Gói chứa các Service của hệ thống
package com.hottopik.service;

// DTO kết quả nhập Excel Hán Việt
import com.hottopik.dto.HanjaImportResultDTO;
// DTO 1 câu hỏi quiz Hán Việt
import com.hottopik.dto.HanjaQuizQuestionDTO;
// DTO 1 gốc Hán Việt
import com.hottopik.dto.HanjaRootDTO;
// File tải lên
import org.springframework.web.multipart.MultipartFile;

// Kiểu danh sách
import java.util.List;
// Kiểu map key-value
import java.util.Map;

// Giao diện Service Hán Việt (gốc chữ Hán + từ liên quan). Cài đặt: HanjaServiceImpl.
// Dùng bởi ContentHanjaController (quản lý), LearnerHanjaController (học viên), ContentPortalController (đếm)
public interface HanjaService {

    // Danh sách gốc theo từ khóa + trạng thái (Content Manager)
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 122, ContentHanjaController.listRoots() dòng 143
    List<HanjaRootDTO> getAllHanjaRoots(String query, String status);

    // Cho học viên: chỉ gốc ACTIVE, có thể tìm theo từ khóa
    // [Luồng] Gọi từ: LearnerHanjaController.getActiveRoots() dòng 54, TheoryController.hanja() dòng 356
    List<HanjaRootDTO> getActiveHanjaRoots(String query);

    // Chi tiết 1 gốc theo id
    // [Luồng] Gọi từ: ContentHanjaController.getRootDetail() dòng 153, ContentHanjaController.deleteRoot() dòng 263, ContentHanjaController.viewHanjaWords() dòng 304, LearnerHanjaController.getRootDetail() dòng 67
    HanjaRootDTO getHanjaRootById(Integer id);

    // Tạo gốc mới
    // [Luồng] Gọi từ: ContentHanjaController.createRoot() dòng 177
    HanjaRootDTO createHanjaRoot(HanjaRootDTO dto);

    // Cập nhật gốc
    // [Luồng] Gọi từ: ContentHanjaController.updateRoot() dòng 220
    HanjaRootDTO updateHanjaRoot(Integer id, HanjaRootDTO dto);

    // Bật/tắt trạng thái gốc
    // [Luồng] Gọi từ: ContentHanjaController.toggleRootStatus() dòng 340
    HanjaRootDTO toggleRootStatus(Integer id);

    // Xóa gốc
    // [Luồng] Gọi từ: ContentHanjaController.deleteRoot() dòng 265
    void deleteHanjaRoot(Integer id);

    // Các từ thuộc 1 gốc
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaWords() dòng 326, ContentHanjaController.getWordsForRoot() dòng 373
    List<com.hottopik.dto.HanjaWordDTO> getWordsByRootId(Integer rootId);

    // Thêm từ vào gốc
    // [Luồng] Gọi từ: ContentHanjaController.createWord() dòng 384
    com.hottopik.dto.HanjaWordDTO createWord(Integer rootId, com.hottopik.dto.HanjaWordDTO dto);

    // Sửa từ
    // [Luồng] Gọi từ: ContentHanjaController.updateWord() dòng 422
    com.hottopik.dto.HanjaWordDTO updateWord(Long vocabId, com.hottopik.dto.HanjaWordDTO dto);

    // Gỡ từ khỏi gốc
    // [Luồng] Gọi từ: ContentHanjaController.deleteWord() dòng 459
    void deleteWord(Integer rootId, Long vocabId);

    // Bật/tắt trạng thái từ
    // [Luồng] Gọi từ: ContentHanjaController.toggleWordStatus() dòng 494
    com.hottopik.dto.HanjaWordDTO toggleWordStatus(Long vocabId);

    // Tạo file Excel mẫu
    // [Luồng] Gọi từ: ContentHanjaController.downloadExcelTemplate() dòng 525
    byte[] exportTemplateExcel();

    // Nhập Excel trực tiếp
    // [Luồng] Gọi từ: ContentHanjaController.importExcel() dòng 545
    HanjaImportResultDTO importExcel(MultipartFile file);

    // Xem trước nhập Excel (chưa lưu)
    // [Luồng] Gọi từ: ContentHanjaController.previewImport() dòng 562
    com.hottopik.dto.HanjaImportPreviewDTO previewImportExcel(MultipartFile file);

    // Xác nhận lưu các gốc đã xem trước
    // [Luồng] Gọi từ: ContentHanjaController.confirmImport() dòng 574, ContentPortalController.confirmGrammarImport() dòng 701
    Map<String, Object> confirmImport(List<HanjaRootDTO> rootsToSave);

    // Tổng số gốc
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 112, ContentPortalController.dashboard() dòng 176
    long getTotalRootsCount();

    // Số gốc đang ACTIVE
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 114
    long getActiveRootsCount();

    // Số gốc bản nháp
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 116
    long getDraftRootsCount();

    // Tổng số từ liên quan
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 118
    long getTotalRelatedWordsCount();

    // Nạp dữ liệu gốc ban đầu khi bảng trống
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    void seedInitialHanjaRootsIfEmpty();

    // Sinh câu hỏi quiz ngẫu nhiên cho chế độ Đoán nghĩa:
    // mỗi câu gồm từ tiếng Hàn, 1 nghĩa đúng, 3 nghĩa sai; count = số câu (mặc định 10)
    // [Luồng] Gọi từ: LearnerHanjaController.getQuizQuestions() dòng 88
    List<HanjaQuizQuestionDTO> getRandomQuizQuestions(int count);

    // Số liệu cho khung tiến độ của học viên
    // [Luồng] Gọi từ: LearnerHanjaController.getStats() dòng 100, TheoryController.hanja() dòng 358
    Map<String, Object> getLearnerStats();
}
