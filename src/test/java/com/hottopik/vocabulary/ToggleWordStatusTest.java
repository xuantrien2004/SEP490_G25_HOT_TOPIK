package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToggleWordStatusTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test
    private Long activeId; // ID từ đang ACTIVE
    private Long inactiveId; // ID từ đang INACTIVE

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo dữ liệu mẫu
        activeId = vocabularyService.getAll().get(0).getId(); // lấy 1 từ đang ACTIVE
        VocabularyDTO second = vocabularyService.saveOrUpdate(new VocabularyDTO(null, "테스트단어", null, "Từ test", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null)); // tạo thêm từ thứ 2
        inactiveId = second.getId(); // lưu ID từ thứ 2
        vocabularyService.toggleWordStatus(inactiveId); // chuyển từ thứ 2 sang INACTIVE
    }

    @Test
    @DisplayName("UTC46 UTCID01 N: đảo từ ACTIVE -> trả về true và status chuyển thành INACTIVE")
    void UTC46_UTCID01_toggleActiveToInactive() {
        assertTrue(vocabularyService.toggleWordStatus(activeId)); // thực hiện đảo trạng thái
        assertEquals("INACTIVE", vocabularyService.getById(activeId).getStatus()); // phải chuyển thành INACTIVE
    }

    @Test
    @DisplayName("UTC46 UTCID02 N: đảo từ INACTIVE -> trả về true và status chuyển thành ACTIVE")
    void UTC46_UTCID02_toggleInactiveToActive() {
        assertTrue(vocabularyService.toggleWordStatus(inactiveId)); // thực hiện bật lại
        assertEquals("ACTIVE", vocabularyService.getById(inactiveId).getStatus()); // phải chuyển thành ACTIVE
    }

    @Test
    @DisplayName("UTC46 UTCID03 B: ID biên nhỏ nhất tồn tại (lấy từ đầu tiên) -> đảo trạng thái thành công")
    void UTC46_UTCID03_toggleMinExistingId() {
        Long minId = vocabularyService.getAll().stream().mapToLong(VocabularyDTO::getId).min().orElseThrow(); // tìm ID nhỏ nhất
        String before = vocabularyService.getById(minId).getStatus(); // ghi nhận trạng thái cũ
        assertTrue(vocabularyService.toggleWordStatus(minId)); // đảo trạng thái
        assertNotEquals(before, vocabularyService.getById(minId).getStatus()); // trạng thái đã thay đổi
    }

    @Test
    @DisplayName("UTC46 UTCID04 B: ID = 0L (biên không hợp lệ) -> trả về false")
    void UTC46_UTCID04_toggleZeroIdReturnsFalse() {
        assertFalse(vocabularyService.toggleWordStatus(0L)); // ID 0 không tồn tại nên trả false
    }

    @Test
    @DisplayName("UTC46 UTCID05 A: ID = 999999L (không tồn tại) -> trả về false")
    void UTC46_UTCID05_toggleNonExistentIdReturnsFalse() {
        assertFalse(vocabularyService.toggleWordStatus(999999L)); // không tìm thấy từ trả về false
    }

    @Test
    @DisplayName("UTC46 UTCID06 A: ID = -1L (âm) -> trả về false")
    void UTC46_UTCID06_toggleNegativeIdReturnsFalse() {
        assertFalse(vocabularyService.toggleWordStatus(-1L)); // ID âm trả về false
    }

    @Test
    @DisplayName("UTC46 UTCID07 A: ID = null -> ConcurrentHashMap.get(null) ném NullPointerException")
    void UTC46_UTCID07_toggleNullIdThrowsNpe() {
        assertThrows(NullPointerException.class, () -> vocabularyService.toggleWordStatus(null)); // null key trên ConcurrentHashMap ném NPE
    }

    @Test
    @DisplayName("UTC46 UTCID08 N: đảo trạng thái 2 lần liên tiếp -> quay về trạng thái ban đầu")
    void UTC46_UTCID08_toggleTwiceRestoresOriginal() {
        String initial = vocabularyService.getById(activeId).getStatus(); // trạng thái ban đầu
        assertTrue(vocabularyService.toggleWordStatus(activeId)); // lần 1: đổi sang INACTIVE
        assertTrue(vocabularyService.toggleWordStatus(activeId)); // lần 2: đổi lại ACTIVE
        assertEquals(initial, vocabularyService.getById(activeId).getStatus()); // quay về đúng trạng thái ban đầu
    }

    @Test
    @DisplayName("UTC46 UTCID09 A: ID đã bị xóa trước đó -> trả về false")
    void UTC46_UTCID09_toggleDeletedIdReturnsFalse() {
        vocabularyService.deleteVocabularyById(inactiveId); // xóa từ trước
        assertFalse(vocabularyService.toggleWordStatus(inactiveId)); // gọi toggle sau khi xóa trả về false
    }

    @Test
    @DisplayName("UTC46 UTCID10 B: ID = Long.MAX_VALUE -> trả về false")
    void UTC46_UTCID10_toggleMaxLongIdReturnsFalse() {
        assertFalse(vocabularyService.toggleWordStatus(Long.MAX_VALUE)); // biên trên Long không tồn tại trả false
    }
}
