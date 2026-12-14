package com.hottopik.service.tuanpm; // gói unit test của TuanPM (Report 5: UTC28–UTC35)

import com.hottopik.dto.GrammarGroupForm; // form nhóm ngữ pháp
import com.hottopik.entity.GrammarGroup; // entity nhóm ngữ pháp
import com.hottopik.repository.GrammarGroupRepository; // repository nhóm ngữ pháp
import com.hottopik.service.GrammarGroupService; // service được kiểm thử
import org.junit.jupiter.api.BeforeEach; // chạy trước mỗi hàm test
import org.junit.jupiter.api.DisplayName; // tên hiển thị
import org.junit.jupiter.api.Test; // đánh dấu hàm test
import org.mockito.ArgumentCaptor; // bắt tham số truyền vào mock

import java.util.ArrayList; // danh sách động
import java.util.List; // kiểu danh sách
import java.util.Optional; // kết quả có thể rỗng

import static org.junit.jupiter.api.Assertions.*; // các hàm assert
import static org.mockito.ArgumentMatchers.any; // khớp tham số bất kỳ
import static org.mockito.Mockito.*; // mock, when, verify

/**
 * UTC34 – GrammarGroupService.saveGroup(GrammarGroupForm form): tạo mới hoặc đổi tên nhóm ngữ pháp.
 * Excel: sheet "UTC34_saveGrammarGroup".
 * Tạo mới lấy số nhóm nhỏ nhất còn trống (1–14) trong cấp; đổi tên giữ nguyên số nhóm.
 * Tên không trùng trong cùng cấp (không phân biệt hoa thường, khoảng trắng); cấp 1–6; tên bắt buộc, tối đa 100 ký tự.
 */
class Utc34SaveGrammarGroupTest {

    GrammarGroupRepository repo; // mock repository nhóm
    GrammarGroupService service; // service được kiểm thử

    @BeforeEach // trước mỗi case
    void setUp() {
        repo = mock(GrammarGroupRepository.class); // tạo mock
        service = new GrammarGroupService(repo); // service dùng mock
        when(repo.save(any())).thenAnswer(i -> { // giống DB: bản ghi mới được gán id khi lưu
            GrammarGroup g = i.getArgument(0); // nhóm được lưu
            if (g.getId() == null) g.setId(100); // gán id mới
            return g; // trả nhóm
        });
    }

    /** Dựng nhóm đang có trong DB. */
    static GrammarGroup group(int id, int level, int no, String name) {
        GrammarGroup g = new GrammarGroup(); // nhóm mới
        g.setId(id); // id
        g.setLevel((short) level); // cấp TOPIK
        g.setGroupNo((short) no); // số nhóm
        g.setNameVi(name); // tên
        g.setStatus("ACTIVE"); // trạng thái
        return g; // trả nhóm
    }

    /** Dựng form gửi lên (id = null là tạo mới). */
    static GrammarGroupForm form(Integer id, int level, String name) {
        GrammarGroupForm f = new GrammarGroupForm(); // form mới
        f.setId(id); // id nhóm
        f.setLevel((short) level); // cấp TOPIK
        f.setNameVi(name); // tên
        return f; // trả form
    }

    /** Giả lập các nhóm đang có trong một cấp TOPIK. */
    void levelHas(int level, GrammarGroup... groups) {
        when(repo.findByLevelOrderByGroupNoAsc((short) level)).thenReturn(new ArrayList<>(List.of(groups))); // danh sách nhóm của cấp
    }

    /** Lấy nhóm đã được truyền vào repo.save(). */
    GrammarGroup savedEntity() {
        ArgumentCaptor<GrammarGroup> captor = ArgumentCaptor.forClass(GrammarGroup.class); // bắt tham số
        verify(repo).save(captor.capture()); // có lưu đúng 1 lần
        return captor.getValue(); // trả nhóm đã lưu
    }

    @Test @DisplayName("UTC34 UTCID01 N: TOPIK 6 có nhóm số 1, 2, 4; tạo \" Nhóm mới \" → groupNo = 3, tên \"Nhóm mới\", ACTIVE")
    void UTC34_UTCID01_createPicksSmallestFreeNumber() {
        levelHas(6, group(1, 6, 1, "A"), group(2, 6, 2, "B"), group(3, 6, 4, "C")); // còn trống số 3

        service.saveGroup(form(null, 6, "  Nhóm mới  ")); // tạo mới

        GrammarGroup saved = savedEntity(); // nhóm đã lưu
        assertEquals((short) 3, saved.getGroupNo()); // số nhỏ nhất còn trống
        assertEquals((short) 6, saved.getLevel()); // TOPIK 6
        assertEquals("Nhóm mới", saved.getNameVi()); // đã bỏ khoảng trắng
        assertEquals("ACTIVE", saved.getStatus()); // hiển thị ngay
    }

    @Test @DisplayName("UTC34 UTCID02 A: TOPIK 6 đã có \"Nối mệnh đề\", tạo \" nối MỆNH đề \" → \"Tên dạng/nhóm \"...\" đã tồn tại trong TOPIK 6.\"")
    void UTC34_UTCID02_duplicateNameIgnoringCaseAndSpaces() {
        levelHas(6, group(1, 6, 1, "Nối mệnh đề")); // tên đã có

        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(null, 6, "  nối MỆNH đề "))); // khác hoa thường / khoảng trắng

        assertTrue(ex.getMessage().startsWith("Tên dạng/nhóm \"")); // đầu thông báo
        assertTrue(ex.getMessage().endsWith("đã tồn tại trong TOPIK 6.")); // cuối thông báo
        verify(repo, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC34 UTCID03 N: TOPIK 5 chưa có nhóm, tạo \"Nối mệnh đề\" (trùng tên ở TOPIK 6 vẫn được) → groupNo = 1")
    void UTC34_UTCID03_sameNameInAnotherLevel() {
        levelHas(5); // TOPIK 5 trống

        service.saveGroup(form(null, 5, "Nối mệnh đề")); // tạo mới

        assertEquals((short) 1, savedEntity().getGroupNo()); // số đầu tiên
        verify(repo, never()).findByLevelOrderByGroupNoAsc((short) 6); // chỉ so tên trong TOPIK 5
    }

    @Test @DisplayName("UTC34 UTCID04 N: đổi tên nhóm id 7 \"Cũ\" (số 3) thành \"cũ\" → giữ groupNo 3, tên \"cũ\"")
    void UTC34_UTCID04_renameKeepsGroupNo() {
        GrammarGroup existing = group(7, 6, 3, "Cũ"); // nhóm id 7
        levelHas(6, existing, group(8, 6, 1, "Khác")); // TOPIK 6 có 2 nhóm
        when(repo.findById(7)).thenReturn(Optional.of(existing)); // tìm thấy nhóm 7

        service.saveGroup(form(7, 6, "cũ")); // đổi tên (trùng với chính nó vẫn được)

        GrammarGroup saved = savedEntity(); // nhóm đã lưu
        assertEquals((short) 3, saved.getGroupNo()); // giữ số nhóm
        assertEquals("cũ", saved.getNameVi()); // tên mới
    }

    @Test @DisplayName("UTC34 UTCID05 A: đổi tên nhóm id 7 thành \"Khác\" (tên của nhóm id 8) → IllegalArgumentException")
    void UTC34_UTCID05_renameToAnotherGroupName() {
        GrammarGroup existing = group(7, 6, 3, "Cũ"); // nhóm id 7
        levelHas(6, existing, group(8, 6, 1, "Khác")); // nhóm id 8 tên "Khác"
        when(repo.findById(7)).thenReturn(Optional.of(existing)); // tìm thấy nhóm 7

        assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(7, 6, "Khác"))); // trùng tên nhóm khác
        verify(repo, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC34 UTCID06 B: TOPIK 1 đã có 14 nhóm, tạo \"Mới\" → \"Mỗi cấp TOPIK chỉ có tối đa 14 dạng/nhóm ngữ pháp.\"")
    void UTC34_UTCID06_levelAlreadyHasFourteenGroups() {
        GrammarGroup[] full = new GrammarGroup[14]; // 14 nhóm
        for (int i = 0; i < 14; i++) full[i] = group(i + 1, 1, i + 1, "N" + i); // số 1..14
        levelHas(1, full); // TOPIK 1 đầy

        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(null, 1, "Mới"))); // tạo thêm

        assertEquals("Mỗi cấp TOPIK chỉ có tối đa 14 dạng/nhóm ngữ pháp.", ex.getMessage()); // đúng thông báo
        verify(repo, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC34 UTCID07 B: cấp TOPIK = 0 và 7 (ngoài khoảng) → \"Cấp TOPIK phải nằm trong khoảng 1 đến 6.\"")
    void UTC34_UTCID07_levelOutOfRange() {
        assertEquals("Cấp TOPIK phải nằm trong khoảng 1 đến 6.",
                assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(null, 0, "Mới"))).getMessage()); // cấp 0
        assertEquals("Cấp TOPIK phải nằm trong khoảng 1 đến 6.",
                assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(null, 7, "Mới"))).getMessage()); // cấp 7
        verify(repo, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC34 UTCID08 A: tên trống \" \" → \"Tên nhóm không được để trống và tối đa 100 ký tự.\"")
    void UTC34_UTCID08_blankName() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(null, 6, "   "))); // tên trống
        assertEquals("Tên nhóm không được để trống và tối đa 100 ký tự.", ex.getMessage()); // đúng thông báo
        verify(repo, never()).save(any()); // không lưu
    }

    @Test @DisplayName("UTC34 UTCID09 B: tên 101 ký tự → \"Tên nhóm không được để trống và tối đa 100 ký tự.\"")
    void UTC34_UTCID09_nameTooLong() {
        var ex = assertThrows(IllegalArgumentException.class, () -> service.saveGroup(form(null, 6, "a".repeat(101)))); // 101 ký tự
        assertEquals("Tên nhóm không được để trống và tối đa 100 ký tự.", ex.getMessage()); // đúng thông báo
        verify(repo, never()).save(any()); // không lưu
    }
}
