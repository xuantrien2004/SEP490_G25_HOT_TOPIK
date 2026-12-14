package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SearchAndFilterVocabTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo dữ liệu mẫu TOPIK 1-6 trong bộ nhớ
    }

    @Test
    @DisplayName("UTC43 UTCID01 N: tìm theo từ tiếng Hàn '가족' -> trả về danh sách chứa từ '가족'")
    void UTC43_UTCID01_searchByKoreanWord() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter("가족", null, null, null, null); // tìm theo từ khóa tiếng Hàn
        assertFalse(res.isEmpty()); // phải có kết quả trả về
        assertTrue(res.stream().anyMatch(v -> "가족".equals(v.getWord()))); // chứa từ "가족" (cấp 1, Gia đình)
    }

    @Test
    @DisplayName("UTC43 UTCID02 N: tìm theo nghĩa tiếng Việt 'môi trường' -> trả về các từ khớp nghĩa")
    void UTC43_UTCID02_searchByVietnameseMeaning() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter("môi trường", null, null, null, null); // tìm theo nghĩa tiếng Việt
        assertFalse(res.isEmpty()); // phải tìm thấy ít nhất 1 từ
        assertTrue(res.stream().anyMatch(v -> v.getMeaning() != null && v.getMeaning().toLowerCase().contains("môi trường"))); // nghĩa chứa "môi trường"
    }

    @Test
    @DisplayName("UTC43 UTCID03 N: tìm theo phiên âm 'ga-jok' -> trả về từ có phiên âm khớp")
    void UTC43_UTCID03_searchByRomanization() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter("ga-jok", null, null, null, null); // tìm theo phiên âm Latin
        assertFalse(res.isEmpty()); // có kết quả khớp phiên âm
        assertTrue(res.stream().anyMatch(v -> "ga-jok".equalsIgnoreCase(v.getRomanization()))); // khớp đúng "ga-jok"
    }

    @Test
    @DisplayName("UTC43 UTCID04 N: lọc kết hợp level=1, topic='Gia đình', wordType='Danh từ', status='ACTIVE'")
    void UTC43_UTCID04_filterCombinedCriteria() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter(null, 1, "Gia đình", "Danh từ", "ACTIVE"); // lọc đủ 4 tiêu chí
        assertFalse(res.isEmpty()); // phải có từ khớp bộ lọc
        assertTrue(res.stream().allMatch(v -> v.getTopikLevel() == 1 // đúng cấp 1
                && "Gia đình".equalsIgnoreCase(v.getTopic()) // đúng chủ đề Gia đình
                && "Danh từ".equalsIgnoreCase(v.getWordType()) // đúng từ loại Danh từ
                && "ACTIVE".equalsIgnoreCase(v.getStatus()))); // đúng trạng thái ACTIVE
    }

    @Test
    @DisplayName("UTC43 UTCID05 B: query chỉ chứa khoảng trắng + ALL -> trả về toàn bộ từ cấp 6 theo ID giảm dần")
    void UTC43_UTCID05_blankQueryAndAllFiltersLevel6() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter("   ", 6, "ALL", "ALL", "ALL"); // khoảng trắng xem như không lọc query
        assertFalse(res.isEmpty()); // cấp 6 có dữ liệu mẫu
        assertTrue(res.stream().allMatch(v -> v.getTopikLevel() == 6)); // tất cả thuộc cấp 6
        for (int i = 1; i < res.size(); i++) {
            assertTrue(res.get(i - 1).getId() >= res.get(i).getId()); // kiểm tra sắp xếp ID giảm dần
        }
    }

    @Test
    @DisplayName("UTC43 UTCID06 B: level=0 (biên dưới <=0) -> bỏ qua lọc cấp, trả về toàn bộ từ theo ID giảm dần")
    void UTC43_UTCID06_levelZeroTreatedAsAll() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter(null, 0, null, null, null); // level <= 0 không lọc cấp độ
        assertEquals(vocabularyService.getTotalCount(), res.size()); // trả về đủ toàn bộ từ vựng trong hệ thống
    }

    @Test
    @DisplayName("UTC43 UTCID07 B: lọc status='INACTIVE' -> chỉ trả về các từ đang ẩn")
    void UTC43_UTCID07_filterInactiveOnly() {
        Long id = vocabularyService.getAll().get(0).getId(); // lấy ID từ đầu tiên
        vocabularyService.toggleWordStatus(id); // chuyển từ này sang INACTIVE để có dữ liệu test
        List<VocabularyDTO> res = vocabularyService.searchAndFilter(null, null, null, null, "INACTIVE"); // lọc chỉ từ INACTIVE
        assertFalse(res.isEmpty()); // phải có ít nhất 1 từ ẩn
        assertTrue(res.stream().allMatch(v -> "INACTIVE".equalsIgnoreCase(v.getStatus()))); // toàn bộ kết quả đều INACTIVE
    }

    @Test
    @DisplayName("UTC43 UTCID08 A: từ khóa không tồn tại 'xyz_not_found' -> trả về danh sách rỗng")
    void UTC43_UTCID08_unknownQueryReturnsEmpty() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter("xyz_not_found", null, null, null, null); // từ khóa không khớp từ nào
        assertTrue(res.isEmpty()); // trả về danh sách rỗng, không ném lỗi
    }

    @Test
    @DisplayName("UTC43 UTCID09 A: level=99 (không tồn tại) -> trả về danh sách rỗng")
    void UTC43_UTCID09_nonExistentLevelReturnsEmpty() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter(null, 99, null, null, null); // cấp 99 không tồn tại
        assertTrue(res.isEmpty()); // trả về danh sách rỗng
    }

    @Test
    @DisplayName("UTC43 UTCID10 A: tìm '가족' nhưng sai cấp/chủ đề (level=6, topic='Gia đình') -> trả về rỗng")
    void UTC43_UTCID10_mismatchedLevelAndTopicReturnsEmpty() {
        List<VocabularyDTO> res = vocabularyService.searchAndFilter("가족", 6, "Gia đình", null, null); // "가족" ở cấp 1, không ở cấp 6
        assertTrue(res.isEmpty()); // trả về danh sách rỗng
    }
}
