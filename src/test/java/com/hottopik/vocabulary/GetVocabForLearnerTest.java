package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GetVocabForLearnerTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test
    private Long hiddenWordId; // ID của 1 từ bị ẩn trong chủ đề Gia đình

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo dữ liệu mẫu
        VocabularyDTO inactive = vocabularyService.saveOrUpdate(new VocabularyDTO(null, "비공개단어", null, "Từ ẩn", "Danh từ",
                1, "Gia đình", null, null, null, "ACTIVE", null, null)); // tạo thêm 1 từ trong "Gia đình"
        hiddenWordId = inactive.getId(); // giữ ID
        vocabularyService.toggleWordStatus(hiddenWordId); // chuyển từ này sang INACTIVE

        vocabularyService.createTopic(1, "Ẩn", "Chủ đề bị ẩn"); // tạo chủ đề "Ẩn" ở cấp 1
        vocabularyService.saveOrUpdate(new VocabularyDTO(null, "숨긴단어", null, "Từ trong chủ đề ẩn", "Danh từ",
                1, "Ẩn", null, null, null, "ACTIVE", null, null)); // thêm từ vào chủ đề
        vocabularyService.toggleTopicStatus(1, "Ẩn", false); // tắt cả chủ đề "Ẩn"
    }

    @Test
    @DisplayName("UTC53 UTCID01 N: level=1, topic='Gia đình' -> chỉ trả về từ ACTIVE (ẩn từ INACTIVE)")
    void UTC53_UTCID01_returnsOnlyActiveWordsInActiveTopic() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, "Gia đình"); // lấy từ cho học viên
        assertFalse(res.isEmpty()); // phải có các từ ACTIVE
        assertTrue(res.stream().allMatch(v -> "ACTIVE".equalsIgnoreCase(v.getStatus()))); // toàn bộ là ACTIVE
        assertTrue(res.stream().noneMatch(v -> hiddenWordId.equals(v.getId()))); // không chứa từ INACTIVE
    }

    @Test
    @DisplayName("UTC53 UTCID02 N: level=1, topic='ALL' -> trả về toàn bộ từ ACTIVE cấp 1")
    void UTC53_UTCID02_topicAllReturnsAllActiveInLevel1() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, "ALL"); // topic = ALL
        assertFalse(res.isEmpty()); // có kết quả
        assertTrue(res.stream().allMatch(v -> v.getTopikLevel() == 1 && "ACTIVE".equalsIgnoreCase(v.getStatus()))); // đều thuộc cấp 1 và ACTIVE
    }

    @Test
    @DisplayName("UTC53 UTCID03 N: level=1, topic=null -> trả về toàn bộ từ ACTIVE cấp 1")
    void UTC53_UTCID03_topicNullReturnsAllActiveInLevel1() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, null); // topic = null
        assertFalse(res.isEmpty()); // có kết quả
        assertTrue(res.stream().allMatch(v -> v.getTopikLevel() == 1 && "ACTIVE".equalsIgnoreCase(v.getStatus()))); // đều thuộc cấp 1 và ACTIVE
    }

    @Test
    @DisplayName("UTC53 UTCID04 N: level=null, topic=null -> trả về toàn bộ từ ACTIVE của tất cả cấp")
    void UTC53_UTCID04_bothNullReturnsAllActiveAcrossLevels() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(null, null); // không lọc cấp và chủ đề
        assertFalse(res.isEmpty()); // có kết quả
        assertTrue(res.stream().allMatch(v -> "ACTIVE".equalsIgnoreCase(v.getStatus()))); // chỉ chứa từ ACTIVE
    }

    @Test
    @DisplayName("UTC53 UTCID05 B: topic 'gia đình' viết thường -> vẫn khớp đúng chủ đề")
    void UTC53_UTCID05_caseInsensitiveTopicMatch() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, "gia đình"); // chữ thường
        assertFalse(res.isEmpty()); // khớp chủ đề "Gia đình"
    }

    @Test
    @DisplayName("UTC53 UTCID06 B: level=null, topic='ALL' -> trả về toàn bộ từ ACTIVE")
    void UTC53_UTCID06_nullLevelAndAllTopic() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(null, "ALL"); // biên null + ALL
        assertEquals(vocabularyService.getActiveCount(), res.size()); // đúng bằng tổng số từ ACTIVE
    }

    @Test
    @DisplayName("UTC53 UTCID07 A: cấp TOPIK 2 đang bị tắt (INACTIVE) -> trả về danh sách rỗng []")
    void UTC53_UTCID07_hiddenLevelReturnsEmpty() {
        vocabularyService.toggleTopikLevelStatus(2, false); // tắt cả cấp 2
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(2, null); // học viên truy vấn cấp 2
        assertTrue(res.isEmpty()); // phải trả về rỗng
    }

    @Test
    @DisplayName("UTC53 UTCID08 A: chủ đề 'Ẩn' ở cấp 1 đang bị tắt -> trả về danh sách rỗng []")
    void UTC53_UTCID08_hiddenTopicReturnsEmpty() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, "Ẩn"); // chủ đề bị Content Manager ẩn
        assertTrue(res.isEmpty()); // học viên không xem được
    }

    @Test
    @DisplayName("UTC53 UTCID09 A: topic không tồn tại -> trả về danh sách rỗng []")
    void UTC53_UTCID09_unknownTopicReturnsEmpty() {
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, "Không tồn tại"); // chủ đề không có
        assertTrue(res.isEmpty()); // trả về rỗng
    }

    @Test
    @DisplayName("UTC53 UTCID10 B: bật lại chủ đề 'Ẩn' -> học viên xem lại được từ trong chủ đề")
    void UTC53_UTCID10_restoredTopicBecomesVisible() {
        vocabularyService.toggleTopicStatus(1, "Ẩn", true); // bật lại chủ đề "Ẩn"
        List<VocabularyDTO> res = vocabularyService.getVocabulariesForLearner(1, "Ẩn"); // truy vấn lại
        assertFalse(res.isEmpty()); // đã hiển thị lại cho học viên
    }
}
