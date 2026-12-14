package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.entity.Grammar; // entity mẫu ngữ pháp
import com.hottopik.entity.GrammarGroup; // entity nhóm ngữ pháp
import com.hottopik.entity.UserSavedGrammar; // dòng "đã lưu vào sổ tay"
import com.hottopik.repository.GrammarRepository; // repository ngữ pháp
import com.hottopik.repository.UserSavedGrammarRepository; // repository sổ tay ngữ pháp
import com.hottopik.service.SavedGrammarService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.mockito.ArgumentCaptor; // bắt tham số truyền vào mock

import java.util.Optional; // kết quả có thể rỗng

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.ArgumentMatchers.any; // khớp tham số bất kỳ
import static org.mockito.Mockito.*; // mock, when, verify

/**
 * UTC30 – SavedGrammarService.toggle(Long userId, Long grammarId): lưu / bỏ lưu ngữ pháp vào sổ tay học viên.
 * Excel: sheet "UTC30_toggleSavedGrammar".
 * Chỉ lưu được ngữ pháp ACTIVE thuộc nhóm ACTIVE; bỏ lưu luôn được phép; khách chưa đăng nhập không lưu được.
 */
class Utc30ToggleSavedGrammarTest {

    static final long USER = 9L; // học viên 9 trong Excel
    static final String NOT_AVAILABLE = "Mẫu ngữ pháp này không tồn tại hoặc hiện không khả dụng."; // thông báo lỗi chung

    UserSavedGrammarRepository saved; // mock sổ tay
    GrammarRepository grammars; // mock ngữ pháp
    SavedGrammarService service; // service được kiểm thử

    @BeforeEach // trước mỗi case
    void setUp() {
        saved = mock(UserSavedGrammarRepository.class); // tạo mock
        grammars = mock(GrammarRepository.class); // tạo mock
        service = new SavedGrammarService(saved, grammars); // service dùng 2 mock
    }

    /** Dựng ngữ pháp với trạng thái của chính nó và của nhóm chứa nó. */
    static Grammar grammar(long id, String status, String groupStatus) {
        GrammarGroup group = new GrammarGroup(); // nhóm
        group.setId(3); // id nhóm
        group.setStatus(groupStatus); // trạng thái nhóm
        Grammar g = new Grammar(); // ngữ pháp
        g.setId(id); // id ngữ pháp
        g.setStatus(status); // trạng thái ngữ pháp
        g.setGrammarGroup(group); // thuộc nhóm
        return g; // trả ngữ pháp
    }

    @Test @DisplayName("UTC30 UTCID01 N: ngữ pháp 5 ACTIVE, nhóm ACTIVE, chưa lưu → true, tạo dòng đã lưu")
    void UTC30_UTCID01_saveActiveGrammar() {
        when(saved.findByUserIdAndGrammar_Id(USER, 5L)).thenReturn(Optional.empty()); // chưa lưu
        when(grammars.findDetailById(5L)).thenReturn(Optional.of(grammar(5, "ACTIVE", "ACTIVE"))); // hợp lệ

        assertTrue(service.toggle(USER, 5L)); // lưu thành công

        ArgumentCaptor<UserSavedGrammar> captor = ArgumentCaptor.forClass(UserSavedGrammar.class); // bắt dòng được lưu
        verify(saved).save(captor.capture()); // có lưu
        assertEquals(USER, captor.getValue().getUserId()); // đúng user
        assertEquals(5L, captor.getValue().getGrammar().getId()); // đúng ngữ pháp
    }

    @Test @DisplayName("UTC30 UTCID02 N: ngữ pháp 5 đã được lưu → false, xoá dòng đã lưu")
    void UTC30_UTCID02_unsaveSavedGrammar() {
        UserSavedGrammar row = new UserSavedGrammar(); // dòng đã lưu
        when(saved.findByUserIdAndGrammar_Id(USER, 5L)).thenReturn(Optional.of(row)); // đã lưu

        assertFalse(service.toggle(USER, 5L)); // bỏ lưu

        verify(saved).delete(row); // xoá dòng
        verify(saved, never()).save(any()); // không lưu thêm
    }

    @Test @DisplayName("UTC30 UTCID03 A: ngữ pháp 1 đang DRAFT → \"" + NOT_AVAILABLE + "\"")
    void UTC30_UTCID03_draftGrammarRejected() {
        when(saved.findByUserIdAndGrammar_Id(USER, 1L)).thenReturn(Optional.empty()); // chưa lưu
        when(grammars.findDetailById(1L)).thenReturn(Optional.of(grammar(1, "DRAFT", "ACTIVE"))); // ngữ pháp DRAFT

        var ex = assertThrows(IllegalArgumentException.class, () -> service.toggle(USER, 1L)); // bị chặn
        assertEquals(NOT_AVAILABLE, ex.getMessage()); // đúng thông báo
        verify(saved, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC30 UTCID04 A: ngữ pháp 2 thuộc nhóm HIDDEN → \"" + NOT_AVAILABLE + "\"")
    void UTC30_UTCID04_hiddenGroupRejected() {
        when(saved.findByUserIdAndGrammar_Id(USER, 2L)).thenReturn(Optional.empty()); // chưa lưu
        when(grammars.findDetailById(2L)).thenReturn(Optional.of(grammar(2, "ACTIVE", "HIDDEN"))); // nhóm bị ẩn

        var ex = assertThrows(IllegalArgumentException.class, () -> service.toggle(USER, 2L)); // bị chặn
        assertEquals(NOT_AVAILABLE, ex.getMessage()); // đúng thông báo
        verify(saved, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC30 UTCID05 A: ngữ pháp 3 không tồn tại → \"" + NOT_AVAILABLE + "\"")
    void UTC30_UTCID05_grammarNotFound() {
        when(saved.findByUserIdAndGrammar_Id(USER, 3L)).thenReturn(Optional.empty()); // chưa lưu
        when(grammars.findDetailById(3L)).thenReturn(Optional.empty()); // không có ngữ pháp

        var ex = assertThrows(IllegalArgumentException.class, () -> service.toggle(USER, 3L)); // bị chặn
        assertEquals(NOT_AVAILABLE, ex.getMessage()); // đúng thông báo
        verify(saved, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC30 UTCID06 N: ngữ pháp 5 đã lưu rồi bị ẩn → vẫn bỏ lưu được, trả false")
    void UTC30_UTCID06_unsaveAfterGrammarHidden() {
        UserSavedGrammar row = new UserSavedGrammar(); // dòng đã lưu
        row.setGrammar(grammar(5, "HIDDEN", "ACTIVE")); // ngữ pháp đã bị ẩn sau khi lưu
        when(saved.findByUserIdAndGrammar_Id(USER, 5L)).thenReturn(Optional.of(row)); // đã lưu

        assertFalse(service.toggle(USER, 5L)); // bỏ lưu

        verify(saved).delete(row); // xoá dòng
        verifyNoInteractions(grammars); // không cần kiểm tra trạng thái ngữ pháp
    }

    @Test @DisplayName("UTC30 UTCID07 A: khách chưa đăng nhập (userId = null) → \"Vui lòng đăng nhập để lưu ngữ pháp.\"")
    void UTC30_UTCID07_guestCannotSave() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.toggle(null, 5L)); // khách
        assertEquals("Vui lòng đăng nhập để lưu ngữ pháp.", ex.getMessage()); // đúng thông báo
        assertTrue(service.getSavedGrammarIds(null).isEmpty()); // khách không có sổ tay
        assertFalse(service.isSaved(null, 5L)); // khách chưa lưu gì
        verifyNoInteractions(saved, grammars); // không truy vấn DB
    }
}
