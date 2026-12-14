package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DeleteTopicTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo dịch vụ mẫu
        vocabularyService.createTopic(1, "Nghệ thuật", "Chủ đề có từ"); // tạo chủ đề có 2 từ
        vocabularyService.saveOrUpdate(new VocabularyDTO(null, "그림", null, "Bức tranh", "Danh từ", 1, "Nghệ thuật", null, null, null, "ACTIVE", null, null)); // từ 1
        vocabularyService.saveOrUpdate(new VocabularyDTO(null, "음악", null, "Âm nhạc", "Danh từ", 1, "Nghệ thuật", null, null, null, "ACTIVE", null, null)); // từ 2
        vocabularyService.createTopic(1, "Trống", "Chủ đề 0 từ"); // tạo chủ đề rỗng 0 từ
    }

    @Test
    @DisplayName("UTC52 UTCID01 N: xóa chủ đề 'Nghệ thuật' ở TOPIK 1 -> trả về 2 và xóa sạch từ bên trong")
    void UTC52_UTCID01_deleteTopicWithTwoWords() {
        int deleted = vocabularyService.deleteTopic(1, "Nghệ thuật"); // xóa chủ đề và cascade 2 từ
        assertEquals(2, deleted); // trả về đúng 2 từ đã xóa
        assertEquals(0, vocabularyService.getWordCountInTopic(1, "Nghệ thuật")); // không còn từ nào
        assertNull(vocabularyService.getTopic(1, "Nghệ thuật")); // chủ đề đã bị xóa
    }

    @Test
    @DisplayName("UTC52 UTCID02 N: xóa 'nghệ thuật' không phân biệt hoa/thường -> vẫn xóa đủ 2 từ")
    void UTC52_UTCID02_deleteTopicCaseInsensitive() {
        int deleted = vocabularyService.deleteTopic(1, "nghệ thuật"); // truyền chữ thường
        assertEquals(2, deleted); // vẫn xóa đúng 2 từ
        assertNull(vocabularyService.getTopic(1, "Nghệ thuật")); // chủ đề bị xóa khỏi topicMap
    }

    @Test
    @DisplayName("UTC52 UTCID03 N: xóa chủ đề 'Trống' có 0 từ -> trả về 0 và xóa khỏi topicMap")
    void UTC52_UTCID03_deleteEmptyTopic() {
        int deleted = vocabularyService.deleteTopic(1, "Trống"); // xóa chủ đề rỗng
        assertEquals(0, deleted); // 0 từ bị xóa
        assertNull(vocabularyService.getTopic(1, "Trống")); // chủ đề đã xóa
    }

    @Test
    @DisplayName("UTC52 UTCID04 B: xóa chủ đề 'Trống' ở cấp 6 (không tồn tại ở cấp 6) -> trả về 0")
    void UTC52_UTCID04_deleteEmptyTopicAtWrongLevel() {
        assertEquals(0, vocabularyService.deleteTopic(6, "Trống")); // cấp 6 không có chủ đề "Trống"
        assertNotNull(vocabularyService.getTopic(1, "Trống")); // chủ đề ở cấp 1 vẫn còn nguyên
    }

    @Test
    @DisplayName("UTC52 UTCID05 B: gọi xóa lại chủ đề đã bị xóa -> trả về 0")
    void UTC52_UTCID05_deleteAlreadyDeletedTopic() {
        assertEquals(0, vocabularyService.deleteTopic(1, "Trống")); // lần 1 xóa xong
        assertEquals(0, vocabularyService.deleteTopic(1, "Trống")); // lần 2 không còn gì để xóa
    }

    @Test
    @DisplayName("UTC52 UTCID06 A: tên chủ đề không tồn tại -> trả về 0, không lỗi")
    void UTC52_UTCID06_deleteNonExistentTopicReturnsZero() {
        assertEquals(0, vocabularyService.deleteTopic(1, "Không tồn tại")); // trả về 0
    }

    @Test
    @DisplayName("UTC52 UTCID07 A: name = null khi cấp 1 có từ vựng -> ném NullPointerException")
    void UTC52_UTCID07_deleteNullTopicNameThrowsNpe() {
        assertThrows(NullPointerException.class, () -> vocabularyService.deleteTopic(1, null)); // name.equalsIgnoreCase() ném NPE khi name null
    }

    @Test
    @DisplayName("UTC52 UTCID08 N: xóa chủ đề không ảnh hưởng từ vựng của chủ đề khác")
    void UTC52_UTCID08_deleteTopicDoesNotAffectOtherTopics() {
        int giaDinhBefore = vocabularyService.getWordCountInTopic(1, "Gia đình"); // đếm từ của "Gia đình"
        vocabularyService.deleteTopic(1, "Nghệ thuật"); // xóa "Nghệ thuật"
        assertEquals(giaDinhBefore, vocabularyService.getWordCountInTopic(1, "Gia đình")); // "Gia đình" vẫn giữ nguyên
    }

    @Test
    @DisplayName("UTC52 UTCID09 A: level = 0 (không hợp lệ) -> trả về 0")
    void UTC52_UTCID09_deleteInvalidLevelReturnsZero() {
        assertEquals(0, vocabularyService.deleteTopic(0, "Nghệ thuật")); // level 0 không xóa được gì
    }

    @Test
    @DisplayName("UTC52 UTCID10 B: xóa chủ đề chứa cả từ ACTIVE và INACTIVE -> xóa cả hai")
    void UTC52_UTCID10_deleteTopicRemovesBothActiveAndInactiveWords() {
        Long oneId = vocabularyService.searchAndFilter(null, 1, "Nghệ thuật", null, null).get(0).getId(); // lấy 1 từ trong chủ đề
        vocabularyService.toggleWordStatus(oneId); // chuyển từ đó sang INACTIVE
        assertEquals(2, vocabularyService.deleteTopic(1, "Nghệ thuật")); // vẫn xóa đủ cả 2 từ (ACTIVE + INACTIVE)
    }
}
