package com.hottopik.vocabulary;

import com.hottopik.dto.VocabularyDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ToggleLevelStatusTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // khởi tạo đủ 6 cấp TOPIK 1-6
    }

    @Test
    @DisplayName("UTC48 UTCID01 N: ẩn TOPIK cấp 2 -> trả về >0, isLevelActive(2)=false, từ chuyển INACTIVE")
    void UTC48_UTCID01_hideLevel2() {
        int affected = vocabularyService.toggleTopikLevelStatus(2, false); // tắt toàn bộ cấp 2
        assertTrue(affected > 0); // có từ vựng bị tắt
        assertFalse(vocabularyService.isLevelActive(2)); // trạng thái cấp 2 là ẩn
        List<VocabularyDTO> list = vocabularyService.searchAndFilter(null, 2, null, null, null); // lấy tất cả từ cấp 2
        assertTrue(list.stream().allMatch(v -> "INACTIVE".equals(v.getStatus()))); // tất cả chuyển INACTIVE
    }

    @Test
    @DisplayName("UTC48 UTCID02 N: bật lại TOPIK cấp 2 -> isLevelActive(2)=true, từ chuyển ACTIVE")
    void UTC48_UTCID02_showLevel2() {
        int hidden = vocabularyService.toggleTopikLevelStatus(2, false); // ẩn trước
        int shown = vocabularyService.toggleTopikLevelStatus(2, true); // bật lại
        assertEquals(hidden, shown); // số từ bật lại khớp số từ đã ẩn
        assertTrue(vocabularyService.isLevelActive(2)); // cấp 2 hoạt động trở lại
    }

    @Test
    @DisplayName("UTC48 UTCID03 B: ẩn TOPIK cấp 1 (biên dưới hợp lệ) -> trả về >0 và ẩn toàn bộ cấp 1")
    void UTC48_UTCID03_hideMinLevel1() {
        int affected = vocabularyService.toggleTopikLevelStatus(1, false); // biên dưới level=1
        assertTrue(affected > 0); // cấp 1 có từ vựng bị ẩn
        assertFalse(vocabularyService.isLevelActive(1)); // cấp 1 chuyển sang ẩn
    }

    @Test
    @DisplayName("UTC48 UTCID04 B: ẩn TOPIK cấp 6 (biên trên hợp lệ) -> trả về >0 và ẩn toàn bộ cấp 6")
    void UTC48_UTCID04_hideMaxLevel6() {
        int affected = vocabularyService.toggleTopikLevelStatus(6, false); // biên trên level=6
        assertTrue(affected > 0); // cấp 6 có từ vựng bị ẩn
        assertFalse(vocabularyService.isLevelActive(6)); // cấp 6 chuyển sang ẩn
    }

    @Test
    @DisplayName("UTC48 UTCID05 B: bật lại TOPIK cấp 6 (biên trên) -> khôi phục toàn bộ từ cấp 6")
    void UTC48_UTCID05_showMaxLevel6() {
        int hidden = vocabularyService.toggleTopikLevelStatus(6, false); // ẩn cấp 6
        int shown = vocabularyService.toggleTopikLevelStatus(6, true); // bật lại cấp 6
        assertEquals(hidden, shown); // khôi phục đúng số lượng
        assertTrue(vocabularyService.isLevelActive(6)); // cấp 6 ACTIVE
    }

    @Test
    @DisplayName("UTC48 UTCID06 A: level = 0 (dưới biên) -> trả về 0")
    void UTC48_UTCID06_levelZeroReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopikLevelStatus(0, false)); // cấp 0 không tồn tại
    }

    @Test
    @DisplayName("UTC48 UTCID07 A: level = 7 (vượt biên) -> trả về 0")
    void UTC48_UTCID07_levelSevenHideReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopikLevelStatus(7, false)); // cấp 7 không tồn tại
    }

    @Test
    @DisplayName("UTC48 UTCID08 A: level = 7 với active=true -> trả về 0")
    void UTC48_UTCID08_levelSevenShowReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopikLevelStatus(7, true)); // cấp 7 không tồn tại
    }

    @Test
    @DisplayName("UTC48 UTCID09 A: level âm (-1) -> trả về 0, không ảnh hưởng dữ liệu")
    void UTC48_UTCID09_negativeLevelReturnsZero() {
        assertEquals(0, vocabularyService.toggleTopikLevelStatus(-1, false)); // level âm không hợp lệ
    }

    @Test
    @DisplayName("UTC48 UTCID10 B: ẩn cấp 1 nhưng các cấp khác (cấp 2) vẫn giữ ACTIVE")
    void UTC48_UTCID10_hideLevel1DoesNotAffectLevel2() {
        vocabularyService.toggleTopikLevelStatus(1, false); // chỉ ẩn cấp 1
        assertFalse(vocabularyService.isLevelActive(1)); // cấp 1 ẩn
        assertTrue(vocabularyService.isLevelActive(2)); // cấp 2 vẫn hoạt động bình thường
    }
}
