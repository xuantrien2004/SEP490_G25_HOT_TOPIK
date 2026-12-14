package com.hottopik.vocabulary;

import com.hottopik.dto.TopicDTO;
import com.hottopik.service.VocabularyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CreateTopicTest {

    private VocabularyService vocabularyService; // dịch vụ từ vựng cần test

    @BeforeEach
    void setUp() {
        vocabularyService = new VocabularyService(); // cấp 1 đã có sẵn chủ đề "Gia đình"
    }

    @Test
    @DisplayName("UTC50 UTCID01 N: tạo chủ đề mới 'Sở thích mới' ở TOPIK 1 -> thành công, status ACTIVE")
    void UTC50_UTCID01_createNewTopicSuccess() {
        TopicDTO created = vocabularyService.createTopic(1, "Sở thích mới", "Mô tả sở thích"); // tạo chủ đề mới
        assertNotNull(created); // phải trả về DTO
        assertEquals("Sở thích mới", created.getName()); // đúng tên chủ đề
        assertEquals("ACTIVE", created.getStatus()); // mặc định ACTIVE
    }

    @Test
    @DisplayName("UTC50 UTCID02 N: tên chủ đề có khoảng trắng thừa '  Du lịch  ' và description=null -> tự trim tên")
    void UTC50_UTCID02_trimTopicNameAndNullDescription() {
        TopicDTO created = vocabularyService.createTopic(1, "  Du lịch  ", null); // truyền tên có khoảng trắng 2 đầu
        assertEquals("Du lịch", created.getName()); // tên được trim sạch khoảng trắng
    }

    @Test
    @DisplayName("UTC50 UTCID03 N: tạo chủ đề 'Gia đình' ở TOPIK 6 (khác cấp với TOPIK 1) -> vẫn cho phép tạo")
    void UTC50_UTCID03_sameNameDifferentLevelAllowed() {
        TopicDTO created = vocabularyService.createTopic(6, "Gia đình", "Chủ đề nâng cao"); // cùng tên nhưng ở cấp 6
        assertNotNull(created); // được phép tạo ở cấp khác
        assertEquals(6, created.getTopikLevel()); // đúng cấp 6
    }

    @Test
    @DisplayName("UTC50 UTCID04 B: tên chủ đề 1 ký tự 'A' ở TOPIK 1 -> tạo thành công")
    void UTC50_UTCID04_singleCharNameLevel1() {
        TopicDTO created = vocabularyService.createTopic(1, "A", null); // tên ngắn nhất 1 ký tự
        assertEquals("A", created.getName()); // lưu thành công
    }

    @Test
    @DisplayName("UTC50 UTCID05 B: tên chủ đề 1 ký tự 'A' ở TOPIK 6 -> tạo thành công")
    void UTC50_UTCID05_singleCharNameLevel6() {
        TopicDTO created = vocabularyService.createTopic(6, "A", "Mô tả"); // biên cấp 6 + tên 1 ký tự
        assertEquals("A", created.getName()); // lưu thành công
    }

    @Test
    @DisplayName("UTC50 UTCID06 A: trùng tên 'Gia đình' ở cùng TOPIK 1 -> ném IllegalArgumentException")
    void UTC50_UTCID06_duplicateNameSameLevelThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.createTopic(1, "Gia đình", "Trùng")); // trùng tên trong cấp 1
        assertTrue(ex.getMessage().contains("đã tồn tại")); // báo lỗi đã tồn tại
    }

    @Test
    @DisplayName("UTC50 UTCID07 A: trùng tên 'gia đình' khác hoa/thường ở cùng TOPIK 1 -> ném IllegalArgumentException")
    void UTC50_UTCID07_duplicateCaseInsensitiveThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.createTopic(1, "gia đình", "Trùng hoa thường")); // trùng không phân biệt hoa thường
        assertTrue(ex.getMessage().contains("đã tồn tại")); // báo lỗi đã tồn tại
    }

    @Test
    @DisplayName("UTC50 UTCID08 A: name = null -> ném NullPointerException")
    void UTC50_UTCID08_nullNameThrowsNpe() {
        assertThrows(NullPointerException.class,
                () -> vocabularyService.createTopic(1, null, "Mô tả")); // gọi name.trim() khi null ném NPE
    }

    @Test
    @DisplayName("UTC50 UTCID09 N: chủ đề vừa tạo có thể truy vấn lại qua getTopic()")
    void UTC50_UTCID09_createdTopicCanBeRetrieved() {
        vocabularyService.createTopic(2, "Ẩm thực", "Món ăn Hàn Quốc"); // tạo chủ đề mới ở cấp 2
        TopicDTO found = vocabularyService.getTopic(2, "Ẩm thực"); // truy vấn lại
        assertNotNull(found); // phải tìm thấy
        assertEquals("Ẩm thực", found.getName()); // khớp tên
    }

    @Test
    @DisplayName("UTC50 UTCID10 A: trùng tên kèm khoảng trắng thừa '  Gia đình  ' ở TOPIK 1 -> vẫn chặn trùng")
    void UTC50_UTCID10_duplicateWithSpacesThrows() {
        assertThrows(IllegalArgumentException.class,
                () -> vocabularyService.createTopic(1, "  Gia đình  ", "Trùng có space")); // trim xong trùng -> chặn
    }
}
