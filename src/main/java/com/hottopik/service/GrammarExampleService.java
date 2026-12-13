
// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Form câu ví dụ (id, câu Hàn, câu Việt, thứ tự)
import com.hottopik.dto.GrammarExampleForm;
// Entity mẫu ngữ pháp
import com.hottopik.entity.Grammar;
// Entity câu ví dụ (dbo.grammar_examples)
import com.hottopik.entity.GrammarExample;
// Repository câu ví dụ
import com.hottopik.repository.GrammarExampleRepository;
// Repository mẫu ngữ pháp
import com.hottopik.repository.GrammarRepository;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Kiểu danh sách
import java.util.List;

// Service câu ví dụ của mẫu ngữ pháp: xem, thêm/sửa, xóa từng câu ví dụ
@Service
public class GrammarExampleService { // khai báo class GrammarExampleService

    // Repository câu ví dụ
    private final GrammarExampleRepository grammarExampleRepository;
    // Repository mẫu ngữ pháp
    private final GrammarRepository grammarRepository;

    // Constructor: Spring truyền repository vào
    // [Luồng] Constructor: Spring tự tạo bean GrammarExampleService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public GrammarExampleService(
            GrammarExampleRepository grammarExampleRepository, // grammarExampleRepository = repo ngữ pháp ví dụ
            GrammarRepository grammarRepository) { // grammarRepository = repo ngữ pháp
        this.grammarExampleRepository = grammarExampleRepository; // gán grammarExampleRepository do Spring truyền vào
        this.grammarRepository = grammarRepository; // gán grammarRepository do Spring truyền vào
    }

    // ===== DANH SÁCH VÍ DỤ CỦA 1 MẪU NGỮ PHÁP =====
    // Lấy danh sách ví dụ của một ngữ pháp (sắp theo thứ tự rồi id)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true)
    public List<GrammarExample> getExamplesByGrammarId(Long grammarId) { // hàm getExamplesByGrammarId: lấy ví dụ theo ngữ pháp id (trả List<GrammarExample>)
        // Không có mẫu -> lỗi
        if (!grammarRepository.existsById(grammarId)) {
            throw new IllegalArgumentException( // báo lỗi
                    "Không tìm thấy ngữ pháp." // tiếp chuỗi của dòng trên
            );
        }

        // Gọi GrammarExampleRepository.findByGrammar_IdOrderBySortOrderAscIdAsc()
        return grammarExampleRepository
                .findByGrammar_IdOrderBySortOrderAscIdAsc(grammarId); // gọi tiếp findByGrammar_IdOrderBySortOrderAscIdAs…
    }

    // ===== THÊM / SỬA 1 CÂU VÍ DỤ =====
    // Thêm hoặc cập nhật một câu ví dụ (form.id rỗng = thêm mới)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional
    public GrammarExample saveExample( // hàm saveExample: lưu ví dụ (trả GrammarExample)
            Long grammarId, // grammarId = id ngữ pháp
            GrammarExampleForm form) { // form = form

        // Kiểm tra form (validateForm bên dưới)
        validateForm(form); // → GrammarExampleService.validateForm() dòng 135

        // Đọc mẫu ngữ pháp
        Grammar grammar = grammarRepository.findById(grammarId)
                .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                        "Không tìm thấy ngữ pháp." // tiếp chuỗi của dòng trên
                ));

        // Câu ví dụ sẽ lưu
        GrammarExample example;

        if (form.getId() == null) { // nếu form.getId() chưa có
            // Thêm mới
            example = new GrammarExample();
        } else { // trường hợp còn lại
            // Sửa -> đọc câu cũ
            example = grammarExampleRepository.findById(form.getId())
                    .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                            "Không tìm thấy câu ví dụ." // tiếp chuỗi của dòng trên
                    ));

            // Câu phải thuộc đúng mẫu ngữ pháp
            if (!example.getGrammar().getId().equals(grammarId)) {
                throw new IllegalArgumentException( // báo lỗi
                        "Câu ví dụ không thuộc ngữ pháp đã chọn." // tiếp chuỗi của dòng trên
                );
            }
        }

        // Gán mẫu, câu Hàn, câu Việt (cắt khoảng trắng)
        example.setGrammar(grammar);
        example.setSentenceKo(form.getSentenceKo().trim()); // gọi example.setSentenceKo()
        example.setSentenceVi(form.getSentenceVi().trim()); // gọi example.setSentenceVi()
        // Thứ tự (không có -> 0)
        example.setSortOrder(
                form.getSortOrder() != null // vòng lặp theo chỉ số
                        ? form.getSortOrder() // tiếp biểu thức của dòng trên
                        : (short) 0 // tiếp biểu thức của dòng trên
        );

        // INSERT/UPDATE dbo.grammar_examples
        return grammarExampleRepository.save(example);
    }

    // ===== XÓA 1 CÂU VÍ DỤ =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional
    public void deleteExample(Long grammarId, Long exampleId) { // hàm deleteExample: xóa ví dụ
        // Đọc câu ví dụ
        GrammarExample example = grammarExampleRepository
                .findById(exampleId) // gọi tiếp findById()
                .orElseThrow(() -> new IllegalArgumentException( // không có thì báo lỗi
                        "Không tìm thấy câu ví dụ." // tiếp chuỗi của dòng trên
                ));

        // Câu phải thuộc đúng mẫu ngữ pháp
        if (!example.getGrammar().getId().equals(grammarId)) {
            throw new IllegalArgumentException( // báo lỗi
                    "Câu ví dụ không thuộc ngữ pháp đã chọn." // tiếp chuỗi của dòng trên
            );
        }

        // DELETE
        grammarExampleRepository.delete(example);
    }

    // Hàm phụ: kiểm tra form câu ví dụ (bắt buộc câu Hàn/Việt ≤ 500 ký tự, thứ tự 0..255)
    // [Luồng] Gọi từ: GrammarExampleService.saveExample() dòng 67
    private void validateForm(GrammarExampleForm form) {
        // Không có form
        if (form == null) {
            throw new IllegalArgumentException( // báo lỗi
                    "Dữ liệu câu ví dụ không được để trống." // tiếp chuỗi của dòng trên
            );
        }

        // Câu tiếng Hàn trống hoặc quá 500 ký tự
        if (form.getSentenceKo() == null
                || form.getSentenceKo().isBlank() // tiếp biểu thức của dòng trên
                || form.getSentenceKo().trim().length() > 500) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Câu tiếng Hàn không được để trống, tối đa 500 ký tự." // tiếp chuỗi của dòng trên
            );
        }

        // Câu tiếng Việt trống hoặc quá 500 ký tự
        if (form.getSentenceVi() == null
                || form.getSentenceVi().isBlank() // tiếp biểu thức của dòng trên
                || form.getSentenceVi().trim().length() > 500) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Câu tiếng Việt không được để trống, tối đa 500 ký tự." // tiếp chuỗi của dòng trên
            );
        }

        // Thứ tự ngoài 0..255
        if (form.getSortOrder() != null
                && (form.getSortOrder() < 0 // tiếp biểu thức của dòng trên
                || form.getSortOrder() > 255)) { // tiếp biểu thức của dòng trên
            throw new IllegalArgumentException( // báo lỗi
                    "Thứ tự câu ví dụ phải nằm trong khoảng 0 đến 255." // tiếp chuỗi của dòng trên
            );
        }
    }
}
