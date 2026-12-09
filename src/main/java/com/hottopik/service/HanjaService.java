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
    List<HanjaRootDTO> getAllHanjaRoots(String query, String status);

    // Cho học viên: chỉ gốc ACTIVE, có thể tìm theo từ khóa
    List<HanjaRootDTO> getActiveHanjaRoots(String query);

    // Chi tiết 1 gốc theo id
    HanjaRootDTO getHanjaRootById(Integer id);

    // Tạo gốc mới
    HanjaRootDTO createHanjaRoot(HanjaRootDTO dto);

    // Cập nhật gốc
    HanjaRootDTO updateHanjaRoot(Integer id, HanjaRootDTO dto);

    // Bật/tắt trạng thái gốc
    HanjaRootDTO toggleRootStatus(Integer id);

    // Xóa gốc
    void deleteHanjaRoot(Integer id);

    // Các từ thuộc 1 gốc
    List<com.hottopik.dto.HanjaWordDTO> getWordsByRootId(Integer rootId);

    // Thêm từ vào gốc
    com.hottopik.dto.HanjaWordDTO createWord(Integer rootId, com.hottopik.dto.HanjaWordDTO dto);

    // Sửa từ
    com.hottopik.dto.HanjaWordDTO updateWord(Long vocabId, com.hottopik.dto.HanjaWordDTO dto);

    // Gỡ từ khỏi gốc
    void deleteWord(Integer rootId, Long vocabId);

    // Bật/tắt trạng thái từ
    com.hottopik.dto.HanjaWordDTO toggleWordStatus(Long vocabId);

    // Tạo file Excel mẫu
    byte[] exportTemplateExcel();

    // Nhập Excel trực tiếp
    HanjaImportResultDTO importExcel(MultipartFile file);

    // Xem trước nhập Excel (chưa lưu)
    com.hottopik.dto.HanjaImportPreviewDTO previewImportExcel(MultipartFile file);

    // Xác nhận lưu các gốc đã xem trước
    Map<String, Object> confirmImport(List<HanjaRootDTO> rootsToSave);

    // Tổng số gốc
    long getTotalRootsCount();

    // Số gốc đang ACTIVE
    long getActiveRootsCount();

    // Số gốc bản nháp
    long getDraftRootsCount();

    // Tổng số từ liên quan
    long getTotalRelatedWordsCount();

    // Nạp dữ liệu gốc ban đầu khi bảng trống
    void seedInitialHanjaRootsIfEmpty();

    // Sinh câu hỏi quiz ngẫu nhiên cho chế độ Đoán nghĩa:
    // mỗi câu gồm từ tiếng Hàn, 1 nghĩa đúng, 3 nghĩa sai; count = số câu (mặc định 10)
    List<HanjaQuizQuestionDTO> getRandomQuizQuestions(int count);

    // Số liệu cho khung tiến độ của học viên
    Map<String, Object> getLearnerStats();
}
