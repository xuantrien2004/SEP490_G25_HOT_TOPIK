package com.hottopik.vocabulary;

import com.hottopik.dto.TopicDTO;
import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UpdateTopicTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // cấp 1 có sẵn "Gia đình"
        vocabularyService.createTopic(1, "Sở thích", "Mô tả ban đầu"); // tạo chủ đề "Sở thích" ở cấp 1
        vocabularyService.saveOrUpdate(new VocabularyDTO(null, "그림", null, "Bức tranh", "Danh từ", 1, "Sở thích", null, null, null, "ACTIVE", null, null)); // thêm từ 1
        vocabularyService.saveOrUpdate(new VocabularyDTO(null, "음악", null, "Âm nhạc", "Danh từ", 1, "Sở thích", null, null, null, "ACTIVE", null, null)); // thêm từ 2
    }

    @Test
    @DisplayName("UTC51 UTCID01 N: đổi tên 'Sở thích' -> 'Nghệ thuật' -> đổi tên Topic và đồng bộ 2 từ bên trong")
    void UTC51_UTCID01_renameTopicAndSyncWords() {
        TopicDTO updated = vocabularyService.updateTopic(1, "Sở thích", "Nghệ thuật", "Mô tả mới"); // đổi tên chủ đề
        assertEquals("Nghệ thuật", updated.getName()); // tên Topic đã đổi
        assertEquals("Mô tả mới", updated.getDescription()); // mô tả đã cập nhật
        assertEquals(2, vocabularyService.getWordCountInTopic(1, "Nghệ thuật")); // cả 2 từ đã chuyển sang tên chủ đề mới
        assertEquals(0, vocabularyService.getWordCountInTopic(1, "Sở thích")); // tên cũ không còn từ nào
    }

    @Test
    @DisplayName("UTC51 UTCID02 N: giữ nguyên tên 'Sở thích', chỉ đổi mô tả -> giữ nguyên tên và cập nhật mô tả")
    void UTC51_UTCID02_keepSameNameUpdateDescription() {
        TopicDTO updated = vocabularyService.updateTopic(1, "Sở thích", "Sở thích", "Mô tả mới"); // giữ nguyên tên cũ
        assertEquals("Sở thích", updated.getName()); // tên giữ nguyên
        assertEquals("Mô tả mới", updated.getDescription()); // mô tả mới được lưu
    }

    @Test
    @DisplayName("UTC51 UTCID03 N: đổi tên sang 'Nghệ thuật' với description=null -> đổi tên và giữ nguyên mô tả cũ")
    void UTC51_UTCID03_renameWithNullDescriptionKeepsOldDescription() {
        TopicDTO updated = vocabularyService.updateTopic(1, "Sở thích", "Nghệ thuật", null); // description = null
        assertEquals("Nghệ thuật", updated.getName()); // tên mới
        assertEquals("Mô tả ban đầu", updated.getDescription()); // mô tả cũ vẫn giữ nguyên
    }

    @Test
    @DisplayName("UTC51 UTCID04 B: giữ nguyên tên và description=null -> không làm mất dữ liệu cũ")
    void UTC51_UTCID04_sameNameAndNullDescriptionNoOp() {
        TopicDTO updated = vocabularyService.updateTopic(1, "Sở thích", "Sở thích", null); // không đổi gì
        assertEquals("Sở thích", updated.getName()); // giữ nguyên tên
        assertEquals("Mô tả ban đầu", updated.getDescription()); // giữ nguyên mô tả
    }

    @Test
    @DisplayName("UTC51 UTCID05 A: oldName không tồn tại -> ném IllegalArgumentException")
    void UTC51_UTCID05_nonExistentOldNameThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.updateTopic(1, "Không tồn tại", "Nghệ thuật", "Mô tả")); // chủ đề cũ không tồn tại
        assertTrue(ex.getMessage().contains("Không tìm thấy chủ đề")); // đúng thông báo lỗi
    }

    @Test
    @DisplayName("UTC51 UTCID06 A: sai cấp độ (level=2 không có 'Sở thích') -> ném IllegalArgumentException")
    void UTC51_UTCID06_wrongLevelThrows() {
        assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.updateTopic(2, "Sở thích", "Nghệ thuật", "Mô tả")); // cấp 2 không có chủ đề này
    }

    @Test
    @DisplayName("UTC51 UTCID07 A: newName trùng chủ đề khác ('Gia đình') trong cùng cấp -> ném IllegalArgumentException")
    void UTC51_UTCID07_duplicateNewNameThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.updateTopic(1, "Sở thích", "Gia đình", "Mô tả")); // trùng tên chủ đề "Gia đình" ở cấp 1
        assertTrue(ex.getMessage().contains("đã tồn tại")); // chặn đổi tên trùng
    }

    @Test
    @DisplayName("UTC51 UTCID08 A: newName = null -> ném NullPointerException")
    void UTC51_UTCID08_nullNewNameThrowsNpe() {
        assertThrows(NullPointerException.class,
                () -> vocabularyService.updateTopic(1, "Sở thích", null, "Mô tả")); // newName.trim() khi null ném NPE
    }

    @Test
    @DisplayName("UTC51 UTCID09 A: oldName = null -> không tìm thấy chủ đề, ném IllegalArgumentException")
    void UTC51_UTCID09_nullOldNameThrows() {
        assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.updateTopic(1, null, "Nghệ thuật", "Mô tả")); // oldName null không khớp chủ đề nào
    }

    @Test
    @DisplayName("UTC51 UTCID10 N: đổi tên có khoảng trắng thừa '  Nghệ thuật  ' -> tự động trim tên mới")
    void UTC51_UTCID10_trimNewNameSpaces() {
        TopicDTO updated = vocabularyService.updateTopic(1, "Sở thích", "  Nghệ thuật  ", "Mô tả"); // tên mới có khoảng trắng
        assertEquals("Nghệ thuật", updated.getName()); // tự trim sạch khoảng trắng
    }
}
