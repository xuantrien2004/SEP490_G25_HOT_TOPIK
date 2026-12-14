package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DeleteVocabularyByIdTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test
    private Long savedId; // ID từ vừa tạo để xóa

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo bộ nhớ mẫu
        VocabularyDTO dto = new VocabularyDTO(null, "삭제테스트", null, "Từ thử nghiệm xóa", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null); // tạo từ mới để test xóa
        savedId = vocabularyService.saveOrUpdate(dto).getId(); // lưu và giữ lại ID
    }

    @Test
    @DisplayName("UTC49 UTCID01 N: xóa ID hợp lệ đang tồn tại -> trả về true và getById == null")
    void UTC49_UTCID01_deleteExistingWordReturnsTrue() {
        assertTrue(vocabularyService.deleteVocabularyById(savedId)); // xóa thành công
        assertNull(vocabularyService.getById(savedId)); // kiểm tra đã biến mất khỏi bộ nhớ
    }

    @Test
    @DisplayName("UTC49 UTCID02 N: gọi xóa lần 2 trên cùng ID vừa xóa -> trả về false")
    void UTC49_UTCID02_deleteTwiceReturnsFalseSecondTime() {
        assertTrue(vocabularyService.deleteVocabularyById(savedId)); // lần 1 thành công
        assertFalse(vocabularyService.deleteVocabularyById(savedId)); // lần 2 không còn nên trả false
    }

    @Test
    @DisplayName("UTC49 UTCID03 B: xóa từ có ID nhỏ nhất trong danh sách mẫu -> trả về true")
    void UTC49_UTCID03_deleteMinExistingId() {
        Long minId = vocabularyService.getAll().stream().mapToLong(VocabularyDTO::getId).min().orElseThrow(); // lấy ID nhỏ nhất
        assertTrue(vocabularyService.deleteVocabularyById(minId)); // xóa thành công
        assertNull(vocabularyService.getById(minId)); // không còn tồn tại
    }

    @Test
    @DisplayName("UTC49 UTCID04 B: ID = 0L (biên không tồn tại) -> trả về false")
    void UTC49_UTCID04_deleteZeroIdReturnsFalse() {
        assertFalse(vocabularyService.deleteVocabularyById(0L)); // ID 0 trả false
    }

    @Test
    @DisplayName("UTC49 UTCID05 A: ID = 999999L (không tồn tại) -> trả về false")
    void UTC49_UTCID05_deleteUnknownIdReturnsFalse() {
        assertFalse(vocabularyService.deleteVocabularyById(999999L)); // không tìm thấy trả false
    }

    @Test
    @DisplayName("UTC49 UTCID06 A: ID âm (-5L) -> trả về false")
    void UTC49_UTCID06_deleteNegativeIdReturnsFalse() {
        assertFalse(vocabularyService.deleteVocabularyById(-5L)); // ID âm trả false
    }

    @Test
    @DisplayName("UTC49 UTCID07 A: ID = null -> ConcurrentHashMap.remove(null) ném NullPointerException")
    void UTC49_UTCID07_deleteNullIdThrowsNpe() {
        assertThrows(NullPointerException.class, () -> vocabularyService.deleteVocabularyById(null)); // null key ném NPE
    }

    @Test
    @DisplayName("UTC49 UTCID08 N: xóa 1 từ không làm ảnh hưởng tổng số các từ khác")
    void UTC49_UTCID08_deleteReducesTotalCountByOne() {
        long before = vocabularyService.getTotalCount(); // đếm tổng trước khi xóa
        assertTrue(vocabularyService.deleteVocabularyById(savedId)); // xóa đúng 1 từ
        assertEquals(before - 1, vocabularyService.getTotalCount()); // tổng số giảm đúng 1
    }

    @Test
    @DisplayName("UTC49 UTCID09 A: ID đã bị xóa cùng chủ đề trước đó -> trả về false")
    void UTC49_UTCID09_deleteAfterTopicDeletedReturnsFalse() {
        VocabularyDTO inTopic = vocabularyService.saveOrUpdate(new VocabularyDTO(null, "임시단어", null, "Tạm", "Danh từ",
                2, "Chủ đề tạm", null, null, null, "ACTIVE", null, null)); // tạo từ trong chủ đề tạm
        vocabularyService.deleteTopic(2, "Chủ đề tạm"); // xóa cả chủ đề
        assertFalse(vocabularyService.deleteVocabularyById(inTopic.getId())); // từ đã bị xóa theo chủ đề nên trả false
    }

    @Test
    @DisplayName("UTC49 UTCID10 B: ID = Long.MAX_VALUE -> trả về false")
    void UTC49_UTCID10_deleteMaxLongIdReturnsFalse() {
        assertFalse(vocabularyService.deleteVocabularyById(Long.MAX_VALUE)); // biên trên Long không tồn tại trả false
    }
}
