package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BulkCreateVocabTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // có sẵn "가족" (ACTIVE, Gia đình)
    }

    @Test
    @DisplayName("UTC45 UTCID01 N: import 2 từ mới hoàn toàn ('칠판', '의자') -> trả về 2")
    void UTC45_UTCID01_bulkCreateTwoNewWords() {
        VocabularyDTO v1 = new VocabularyDTO(null, "칠판", "chil-pan", "Bảng đen", "Danh từ", 1, "Trường học", null, null, null, "ACTIVE", null, null); // từ mới 1
        VocabularyDTO v2 = new VocabularyDTO(null, "의자", "ui-ja", "Ghế ngồi", "Danh từ", 1, "Trường học", null, null, null, "ACTIVE", null, null); // từ mới 2
        int count = vocabularyService.bulkCreate(List.of(v1, v2)); // gọi import hàng loạt
        assertEquals(2, count); // lưu đủ 2 từ mới
    }

    @Test
    @DisplayName("UTC45 UTCID02 N: trùng DB ('가족') và trùng trong batch ('시계' x2) -> chỉ tạo 1")
    void UTC45_UTCID02_deduplicateDbAndInBatch() {
        VocabularyDTO dupDb = new VocabularyDTO(null, "가족", null, "Gia đình mới", "Danh từ", 1, "Gia đình", null, null, null, "ACTIVE", null, null); // trùng từ đã ACTIVE
        VocabularyDTO w1 = new VocabularyDTO(null, "시계", null, "Đồng hồ", "Danh từ", 1, "Đồ vật", null, null, null, "ACTIVE", null, null); // từ mới hợp lệ
        VocabularyDTO w2 = new VocabularyDTO(null, "시계", null, "Đồng hồ đeo tay", "Danh từ", 1, "Đồ vật", null, null, null, "ACTIVE", null, null); // trùng trong batch
        int count = vocabularyService.bulkCreate(List.of(dupDb, w1, w2)); // gọi import
        assertEquals(1, count); // chỉ tạo đúng 1 từ "시계"
    }

    @Test
    @DisplayName("UTC45 UTCID03 N: import đè từ đang INACTIVE và bản ghi cũ thiếu chủ đề -> trả về 2")
    void UTC45_UTCID03_allowInactiveAndTopiclessExisting() {
        VocabularyDTO inactive = vocabularyService.saveOrUpdate(new VocabularyDTO(null, "엑셀재등록", "", "Cũ", "Danh từ", 1, "Dữ liệu cũ", null, null, null, "ACTIVE", null, null)); // tạo bản ghi cũ
        vocabularyService.toggleWordStatus(inactive.getId()); // ẩn sang INACTIVE
        vocabularyService.saveOrUpdate(new VocabularyDTO(null, "엑셀누락", "", "Thiếu chủ đề", "Danh từ", 1, "", null, null, null, "ACTIVE", null, null)); // bản ghi thiếu topic

        VocabularyDTO imp1 = new VocabularyDTO(null, "엑셀재등록", "", "Mới 1", "Danh từ", 1, "Chủ đề mới", null, null, null, "ACTIVE", null, null); // import lại từ INACTIVE
        VocabularyDTO imp2 = new VocabularyDTO(null, "엑셀누락", "", "Mới 2", "Danh từ", 1, "Chủ đề mới", null, null, null, "ACTIVE", null, null); // import lại từ thiếu chủ đề
        assertEquals(2, vocabularyService.bulkCreate(List.of(imp1, imp2))); // cả 2 đều được import
    }

    @Test
    @DisplayName("UTC45 UTCID04 B: import 1 từ hợp lệ (biên tối thiểu) -> trả về 1")
    void UTC45_UTCID04_singleValidItem() {
        VocabularyDTO single = new VocabularyDTO(null, "연필깎이", null, "Cái gọt bút chì", "Danh từ", 1, "Đồ vật", null, null, null, "ACTIVE", null, null); // đúng 1 phần tử mới chưa có trong dữ liệu mẫu
        assertEquals(1, vocabularyService.bulkCreate(List.of(single))); // trả về 1
    }

    @Test
    @DisplayName("UTC45 UTCID05 B: truyền danh sách rỗng [] -> trả về 0")
    void UTC45_UTCID05_emptyListReturnsZero() {
        assertEquals(0, vocabularyService.bulkCreate(Collections.emptyList())); // danh sách rỗng không thêm bản ghi nào
    }

    @Test
    @DisplayName("UTC45 UTCID06 B: truyền batch toàn từ trùng DB ('가족') và trùng nhau -> chỉ lưu 1")
    void UTC45_UTCID06_duplicateBatchBoundary() {
        VocabularyDTO dupDb = new VocabularyDTO(null, "가족", null, "Gia đình", "Danh từ", 1, "Gia đình", null, null, null, "ACTIVE", null, null); // đã tồn tại
        VocabularyDTO w1 = new VocabularyDTO(null, "시계", null, "Đồng hồ", "Danh từ", 1, "Đồ vật", null, null, null, "ACTIVE", null, null); // mới
        VocabularyDTO w2 = new VocabularyDTO(null, "시계", null, "Đồng hồ", "Danh từ", 1, "Đồ vật", null, null, null, "ACTIVE", null, null); // trùng
        assertEquals(1, vocabularyService.bulkCreate(List.of(dupDb, w1, w2))); // chỉ lưu 1
    }

    @Test
    @DisplayName("UTC45 UTCID07 A: truyền list = null -> trả về 0 an toàn, không ném lỗi")
    void UTC45_UTCID07_nullListReturnsZero() {
        assertEquals(0, vocabularyService.bulkCreate(null)); // list null được xử lý an toàn trả về 0
    }

    @Test
    @DisplayName("UTC45 UTCID08 A: danh sách rỗng khi DB đã có '가족' -> trả về 0")
    void UTC45_UTCID08_emptyListWithSeededDbReturnsZero() {
        assertEquals(0, vocabularyService.bulkCreate(List.of())); // không thêm từ nào
    }

    @Test
    @DisplayName("UTC45 UTCID09 A: chỉ có từ INACTIVE trước đó -> vẫn import được bản ghi mới")
    void UTC45_UTCID09_reimportInactiveWord() {
        VocabularyDTO inactive = vocabularyService.saveOrUpdate(new VocabularyDTO(null, "엑셀재등록", "", "Cũ", "Danh từ", 1, "Cũ", null, null, null, "ACTIVE", null, null)); // tạo từ
        vocabularyService.toggleWordStatus(inactive.getId()); // tắt sang INACTIVE
        VocabularyDTO imp = new VocabularyDTO(null, "엑셀재등록", "", "Mới", "Danh từ", 1, "Mới", null, null, null, "ACTIVE", null, null); // import lại
        assertEquals(1, vocabularyService.bulkCreate(List.of(imp))); // cho phép tạo mới
    }

    @Test
    @DisplayName("UTC45 UTCID10 A: bulkCreate với list có 1 từ trùng DB duy nhất -> trả về 0")
    void UTC45_UTCID10_onlyExistingWordReturnsZero() {
        VocabularyDTO dupDb = new VocabularyDTO(null, "가족", null, "Gia đình", "Danh từ", 1, "Gia đình", null, null, null, "ACTIVE", null, null); // trùng hoàn toàn với DB
        assertEquals(0, vocabularyService.bulkCreate(List.of(dupDb))); // bị bỏ qua, trả về 0
    }
}
