package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ToggleTopicStatusTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // có sẵn chủ đề "Gia đình" ở TOPIK 1
        vocabularyService.createTopic(1, "Chủ đề rỗng", "Không có từ"); // tạo thêm chủ đề rỗng 0 từ
    }

    @Test
    @DisplayName("UTC47 UTCID01 N: ẩn chủ đề 'Gia đình' ở TOPIK 1 -> trả về >0 và toàn bộ từ thành INACTIVE")
    void UTC47_UTCID01_hideTopicAtLevel1() {
        int affected = vocabularyService.toggleTopicStatus(1, "Gia đình", false); // tắt chủ đề Gia đình cấp 1
        assertTrue(affected > 0); // có từ bị ảnh hưởng
        List<VocabularyDTO> words = vocabularyService.searchAndFilter(null, 1, "Gia đình", null, null); // lấy lại các từ trong chủ đề
        assertTrue(words.stream().allMatch(v -> "INACTIVE".equals(v.getStatus()))); // toàn bộ phải chuyển INACTIVE
    }

    @Test
    @DisplayName("UTC47 UTCID02 N: bật lại chủ đề 'Gia đình' đang bị ẩn -> trả về đúng số từ và chuyển ACTIVE")
    void UTC47_UTCID02_showHiddenTopicAtLevel1() {
        int hidden = vocabularyService.toggleTopicStatus(1, "Gia đình", false); // ẩn trước
        int shown = vocabularyService.toggleTopicStatus(1, "Gia đình", true); // bật lại
        assertEquals(hidden, shown); // số lượng từ khôi phục khớp với số từ đã ẩn
        List<VocabularyDTO> words = vocabularyService.searchAndFilter(null, 1, "Gia đình", null, null); // kiểm tra trạng thái
        assertTrue(words.stream().allMatch(v -> "ACTIVE".equals(v.getStatus()))); // toàn bộ đều ACTIVE
    }

    @Test
    @DisplayName("UTC47 UTCID03 N: ẩn 'Gia đình' ở TOPIK 6 (không có ở cấp 6) -> trả về 0, không ảnh hưởng cấp 1")
    void UTC47_UTCID03_topicAtWrongLevelAffectsZero() {
        int affected = vocabularyService.toggleTopicStatus(6, "Gia đình", false); // Gia đình chỉ có ở cấp 1
        assertEquals(0, affected); // cấp 6 không có từ nào bị ảnh hưởng
        assertFalse(vocabularyService.getVocabulariesForLearner(1, "Gia đình").isEmpty()); // cấp 1 vẫn nguyên vẹn
    }

    @Test
    @DisplayName("UTC47 UTCID04 B: ẩn chủ đề rỗng (0 từ) ở TOPIK 1 -> trả về 0 và Topic chuyển INACTIVE")
    void UTC47_UTCID04_hideEmptyTopic() {
        int affected = vocabularyService.toggleTopicStatus(1, "Chủ đề rỗng", false); // ẩn chủ đề 0 từ
        assertEquals(0, affected); // 0 từ bị ảnh hưởng
        assertEquals("INACTIVE", vocabularyService.getTopic(1, "Chủ đề rỗng").getStatus()); // trạng thái Topic đổi sang INACTIVE
    }

    @Test
    @DisplayName("UTC47 UTCID05 B: bật chủ đề rỗng (0 từ) ở TOPIK 6 -> trả về 0")
    void UTC47_UTCID05_showEmptyTopicAtLevel6() {
        assertEquals(0, vocabularyService.toggleTopicStatus(6, "Chủ đề rỗng", true)); // trả về 0
    }

    @Test
    @DisplayName("UTC47 UTCID06 A: chủ đề không tồn tại -> trả về 0")
    void UTC47_UTCID06_nonExistentTopicReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopicStatus(1, "Không tồn tại", false)); // không có từ nào bị ảnh hưởng
    }

    @Test
    @DisplayName("UTC47 UTCID07 A: level = 0 (ngoài phạm vi) -> trả về 0")
    void UTC47_UTCID07_invalidLevelReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopicStatus(0, "Gia đình", false)); // level 0 không khớp từ nào
    }

    @Test
    @DisplayName("UTC47 UTCID08 A: topic = null -> trả về 0 và không ném lỗi")
    void UTC47_UTCID08_nullTopicReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopicStatus(1, null, false)); // topic null được chặn sớm trả về 0
    }

    @Test
    @DisplayName("UTC47 UTCID09 N: ẩn 'gia đình' không phân biệt chữ hoa/thường -> vẫn khớp và ẩn thành công")
    void UTC47_UTCID09_caseInsensitiveTopicName() {
        int affected = vocabularyService.toggleTopicStatus(1, "gia đình", false); // truyền chữ thường
        assertTrue(affected > 0); // vẫn nhận diện đúng chủ đề "Gia đình"
    }

    @Test
    @DisplayName("UTC47 UTCID10 B: topic chỉ chứa khoảng trắng \"   \" -> trả về 0")
    void UTC47_UTCID10_blankTopicReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopicStatus(1, "   ", true)); // topic rỗng trả về 0
    }
}
