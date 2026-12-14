package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SaveOrUpdateVocabTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test
    private VocabularyDTO existingHaengbok; // từ "행복" (Danh từ) dựng sẵn cho các ca trùng/sửa

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo dịch vụ với dữ liệu mẫu
        VocabularyDTO seed = new VocabularyDTO(null, "행복", "haeng-bok", "Hạnh phúc", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // tạo dữ liệu nền "행복"
        existingHaengbok = vocabularyService.saveOrUpdate(seed); // lưu sẵn vào hệ thống
    }

    @Test
    @DisplayName("UTC44 UTCID01 N: thêm mới từ '사랑하다' (id=null) -> sinh id, status ACTIVE")
    void UTC44_UTCID01_createNewWordSuccess() {
        VocabularyDTO dto = new VocabularyDTO(null, "사랑하다", "sa-rang-ha-da", "Yêu thương", "Động từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // chuẩn bị từ mới
        VocabularyDTO saved = vocabularyService.saveOrUpdate(dto); // gọi hàm lưu mới
        assertNotNull(saved.getId()); // phải được cấp ID mới
        assertEquals("사랑하다", saved.getWord()); // giữ đúng từ tiếng Hàn
        assertEquals("ACTIVE", saved.getStatus()); // trạng thái ACTIVE
    }

    @Test
    @DisplayName("UTC44 UTCID02 N: cập nhật từ '행복' đã có (id > 0) -> giữ nguyên ID và cập nhật nghĩa")
    void UTC44_UTCID02_updateExistingWordSuccess() {
        existingHaengbok.setMeaning("Hạnh phúc viên mãn"); // sửa nghĩa tiếng Việt
        VocabularyDTO updated = vocabularyService.saveOrUpdate(existingHaengbok); // gọi hàm cập nhật
        assertEquals(existingHaengbok.getId(), updated.getId()); // giữ nguyên ID cũ
        assertEquals("Hạnh phúc viên mãn", updated.getMeaning()); // nghĩa mới đã được lưu
    }

    @Test
    @DisplayName("UTC44 UTCID03 N: thêm từ '행복' khác từ loại ('Tính từ') và trống phiên âm -> tự sinh romanization và tạo Topic mới")
    void UTC44_UTCID03_sameWordDifferentPosAndAutoRomanize() {
        VocabularyDTO dto = new VocabularyDTO(null, "행복", null, "Hạnh phúc (tính từ)", "Tính từ",
                2, "Chủ đề mới", null, null, null, "ACTIVE", null, null); // cùng từ nhưng khác từ loại, romanization=null
        VocabularyDTO saved = vocabularyService.saveOrUpdate(dto); // lưu từ mới
        assertNotNull(saved.getId()); // lưu thành công với ID mới
        assertNotEquals(existingHaengbok.getId(), saved.getId()); // khác ID với bản Danh từ
        assertEquals("haeng-bok", saved.getRomanization()); // tự động sinh phiên âm Latin
        assertNotNull(vocabularyService.getTopic(2, "Chủ đề mới")); // tự động tạo chủ đề mới ở cấp 2
    }

    @Test
    @DisplayName("UTC44 UTCID04 B: dto.id = 0L (biên tạo mới) -> vẫn hiểu là thêm mới và tự sinh romanization")
    void UTC44_UTCID04_zeroIdTreatedAsCreate() {
        VocabularyDTO dto = new VocabularyDTO(0L, "사랑하다", "", "Yêu thương", "Động từ",
                2, "Chủ đề mới", null, null, null, "ACTIVE", null, null); // id = 0L là biên tạo mới
        VocabularyDTO saved = vocabularyService.saveOrUpdate(dto); // gọi hàm lưu
        assertTrue(saved.getId() > 0); // được cấp ID dương mới
        assertFalse(saved.getRomanization().isBlank()); // phiên âm tự sinh không rỗng
    }

    @Test
    @DisplayName("UTC44 UTCID05 B: thêm mới trùng '행복' + 'Danh từ' với romanization=null -> ném IllegalArgumentException")
    void UTC44_UTCID05_duplicateWithNullRomanizationThrows() {
        VocabularyDTO dup = new VocabularyDTO(null, "행복", null, "Trùng", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // trùng 100% từ + loại từ
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> vocabularyService.saveOrUpdate(dup)); // phải chặn trùng
        assertTrue(ex.getMessage().contains("đã tồn tại trong hệ thống")); // đúng thông báo lỗi trùng lặp
    }

    @Test
    @DisplayName("UTC44 UTCID06 A: thêm mới trùng '행복' + 'Danh từ' -> ném IllegalArgumentException")
    void UTC44_UTCID06_duplicateWordAndPosThrows() {
        VocabularyDTO dup = new VocabularyDTO(null, "행복", "haeng-bok", "Trùng lặp", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // trùng từ và từ loại
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> vocabularyService.saveOrUpdate(dup)); // ném lỗi
        assertTrue(ex.getMessage().contains("đã tồn tại trong hệ thống")); // đúng thông báo
    }

    @Test
    @DisplayName("UTC44 UTCID07 A: cập nhật bản ghi khác thành trùng '행복' + 'Danh từ' -> ném IllegalArgumentException")
    void UTC44_UTCID07_updateIntoDuplicateThrows() {
        VocabularyDTO other = vocabularyService.saveOrUpdate(new VocabularyDTO(null, "기쁨", "gi-ppeum", "Niềm vui", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null)); // tạo bản ghi khác
        other.setWord("행복"); // đổi từ thành từ đã tồn tại cùng loại từ
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> vocabularyService.saveOrUpdate(other)); // chặn khi cập nhật
        assertTrue(ex.getMessage().contains("đã tồn tại trong hệ thống")); // báo lỗi trùng
    }

    @Test
    @DisplayName("UTC44 UTCID08 B: word rỗng \"\" khi thêm mới -> vẫn lưu bình thường (không vấp kiểm tra trùng)")
    void UTC44_UTCID08_emptyWordCreatesRecord() {
        VocabularyDTO dto = new VocabularyDTO(null, "", null, "Rỗng", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // word rỗng (biên)
        VocabularyDTO saved = vocabularyService.saveOrUpdate(dto); // thực thi
        assertNotNull(saved.getId()); // có ID mới
        assertEquals("", saved.getWord()); // word lưu chuỗi rỗng
    }

    @Test
    @DisplayName("UTC44 UTCID09 A: word = null khi thêm mới -> không ném lỗi, lưu chuỗi rỗng")
    void UTC44_UTCID09_nullWordHandledGracefully() {
        VocabularyDTO dto = new VocabularyDTO(null, null, null, "Null word", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // word = null
        VocabularyDTO saved = vocabularyService.saveOrUpdate(dto); // thực thi
        assertNotNull(saved.getId()); // vẫn trả về DTO có ID
    }

    @Test
    @DisplayName("UTC44 UTCID10 A: dto.id = 0L nhưng trùng '행복' + 'Danh từ' -> ném IllegalArgumentException")
    void UTC44_UTCID10_zeroIdDuplicateThrows() {
        VocabularyDTO dup = new VocabularyDTO(0L, "행복", "haeng-bok", "Trùng biên 0", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // id = 0L và trùng từ + loại từ
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> vocabularyService.saveOrUpdate(dup)); // phải chặn
        assertTrue(ex.getMessage().contains("đã tồn tại trong hệ thống")); // đúng thông báo lỗi
    }
}
