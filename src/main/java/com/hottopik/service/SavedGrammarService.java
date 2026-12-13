// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Entity mẫu ngữ pháp
import com.hottopik.entity.Grammar;
// Entity "ngữ pháp đã lưu" của học viên (dbo.user_saved_grammars)
import com.hottopik.entity.UserSavedGrammar;
// Repository mẫu ngữ pháp
import com.hottopik.repository.GrammarRepository;
// Repository ngữ pháp đã lưu
import com.hottopik.repository.UserSavedGrammarRepository;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;

// Tập hợp có thể thêm phần tử
import java.util.HashSet;
// Kiểu danh sách
import java.util.List;
// Giá trị có thể rỗng
import java.util.Optional;
// Kiểu tập hợp
import java.util.Set;

// Service lưu / bỏ lưu mẫu ngữ pháp vào "Sổ ngữ pháp" của học viên.
// Dùng bởi TheoryController (nút ⭐ trên trang ngữ pháp và trang Sổ ngữ pháp)
@Service
public class SavedGrammarService { // khai báo class SavedGrammarService

    // Repository ngữ pháp đã lưu
    private final UserSavedGrammarRepository savedRepository;
    // Repository mẫu ngữ pháp
    private final GrammarRepository grammarRepository;

    // Constructor: Spring truyền repository vào
    public SavedGrammarService(UserSavedGrammarRepository savedRepository, GrammarRepository grammarRepository) {
        this.savedRepository = savedRepository; // gán savedRepository do Spring truyền vào
        this.grammarRepository = grammarRepository; // gán grammarRepository do Spring truyền vào
    }

    // ===== LƯU / BỎ LƯU 1 MẪU NGỮ PHÁP =====
    // Đảo trạng thái lưu và trả về trạng thái mới (true = đã lưu).
    // Chỉ cho lưu mẫu đang hiển thị với học viên; bỏ lưu thì luôn được, kể cả khi mẫu đã bị ẩn sau đó.
    @Transactional
    public boolean toggle(Long userId, Long grammarId) { // hàm toggle: bật/tắt (trả boolean)
        // Chưa đăng nhập -> lỗi
        if (userId == null) throw new IllegalArgumentException("Vui lòng đăng nhập để lưu ngữ pháp.");
        // Tìm bản ghi đã lưu (user_id, grammar_id)
        Optional<UserSavedGrammar> existing = savedRepository.findByUserIdAndGrammar_Id(userId, grammarId);
        // Đã lưu -> xóa (bỏ lưu), trả false
        if (existing.isPresent()) {
            savedRepository.delete(existing.get()); // gọi savedRepository.delete()
            return false; // trả false
        }
        // Chưa lưu -> đọc mẫu, chỉ nhận mẫu ACTIVE thuộc nhóm ACTIVE
        Grammar grammar = grammarRepository.findDetailById(grammarId)
                .filter(g -> "ACTIVE".equalsIgnoreCase(g.getStatus())) // lọc phần tử
                .filter(g -> g.getGrammarGroup() != null && "ACTIVE".equalsIgnoreCase(g.getGrammarGroup().getStatus())) // lọc phần tử
                .orElseThrow(() -> new IllegalArgumentException("Mẫu ngữ pháp này không tồn tại hoặc hiện không khả dụng.")); // không có thì báo lỗi
        // Tạo bản ghi đã lưu
        UserSavedGrammar saved = new UserSavedGrammar();
        saved.setUserId(userId); // gọi saved.setUserId()
        saved.setGrammar(grammar); // gọi saved.setGrammar()
        // Unique (user_id, grammar_id) chặn lưu trùng khi bấm 2 lần quá nhanh; controller báo lỗi thay vì lưu 2 dòng.
        savedRepository.save(saved);
        // Đã lưu
        return true;
    }

    // ===== DANH SÁCH NGỮ PHÁP ĐÃ LƯU =====
    // Chỉ ngữ pháp và nhóm còn đang hiển thị, mới nhất trước (trang Sổ ngữ pháp)
    @Transactional(readOnly = true)
    public List<UserSavedGrammar> getSavedGrammars(Long userId) { // hàm getSavedGrammars: lấy Saved Grammars (trả List<UserSavedGrammar>)
        // Chưa đăng nhập -> rỗng
        if (userId == null) return List.of();
        // Gọi UserSavedGrammarRepository.findVisibleByUserId()
        return savedRepository.findVisibleByUserId(userId);
    }

    // ===== TẬP ID NGỮ PHÁP ĐÃ LƯU =====
    // Dùng để tô nút ⭐ trên danh sách
    @Transactional(readOnly = true)
    public Set<Long> getSavedGrammarIds(Long userId) { // hàm getSavedGrammarIds: lấy Saved ngữ pháp Ids (trả Set<Long>)
        // Chưa đăng nhập -> rỗng
        if (userId == null) return Set.of();
        // Gọi UserSavedGrammarRepository.findGrammarIdsByUserId()
        return new HashSet<>(savedRepository.findGrammarIdsByUserId(userId));
    }

    // ===== ĐÃ LƯU NGỮ PHÁP NÀY CHƯA =====
    @Transactional(readOnly = true)
    public boolean isSaved(Long userId, Long grammarId) { // hàm isSaved: đã lưu (trả boolean)
        // Có đủ id và tìm thấy bản ghi đã lưu
        return userId != null && grammarId != null
                && savedRepository.findByUserIdAndGrammar_Id(userId, grammarId).isPresent(); // tiếp biểu thức của dòng trên
    }
}
