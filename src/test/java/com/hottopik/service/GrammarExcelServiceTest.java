package com.hottopik.service;

import com.hottopik.dto.GrammarForm;
import com.hottopik.entity.Grammar;
import com.hottopik.entity.GrammarGroup;
import com.hottopik.repository.GrammarGroupRepository;
import com.hottopik.repository.GrammarRepository;
import org.apache.poi.ss.usermodel.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Nhập ngữ pháp toàn cục (nhiều cấp / nhiều nhóm trong 1 file).
 * Các hàm nhập theo 1 nhóm (buildTemplate, preview, confirmImport) được kiểm thử theo Report 5
 * trong gói com.hottopik.service.tuanpm (UTC31–UTC33).
 */
class GrammarExcelServiceTest {
    private final GrammarRepository grammars = mock(GrammarRepository.class);
    private final GrammarGroupRepository groups = mock(GrammarGroupRepository.class);
    private final GrammarService grammarService = mock(GrammarService.class);
    private final GrammarExcelService service = new GrammarExcelService(grammars, groups, grammarService);

    GrammarExcelServiceTest() {
        GrammarGroup g = new GrammarGroup();
        g.setId(7);
        g.setLevel((short) 2);
        g.setGroupNo((short) 1);
        g.setNameVi("Nối mệnh đề");
        when(groups.findById(7)).thenReturn(Optional.of(g));
        Grammar existing = new Grammar();
        existing.setPattern("-고 싶다");
        existing.setSortOrder((short) 4);
        when(grammars.findByGrammarGroup_IdOrderBySortOrderAscIdAsc(7)).thenReturn(new ArrayList<>(List.of(existing)));
    }

    private static MockMultipartFile xlsx(byte[] bytes) {
        return new MockMultipartFile("file", "ngu-phap.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
    }

    private byte[] globalTemplateWith(String[][] rows) throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(service.buildGlobalTemplate(2)));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.getSheetAt(0);
            for (int r = s.getLastRowNum(); r >= 1; r--) if (s.getRow(r) != null) s.removeRow(s.getRow(r));
            for (int r = 0; r < rows.length; r++) {
                Row row = s.createRow(r + 1);
                for (int c = 0; c < rows[r].length; c++) row.createCell(c).setCellValue(rows[r][c]);
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void previewGlobalDetectsExistingGroupsDuplicatesInGroupAndNewGroups() throws Exception {
        GrammarGroup existingGroup = groups.findById(7).orElseThrow();
        when(groups.findAllByOrderByLevelAscGroupNoAsc()).thenReturn(List.of(existingGroup));

        byte[] file = globalTemplateWith(new String[][]{
                {"2", "nối mệnh đề", "-고 싶다", "Muốn", "", "", "", "Không", "", ""},
                {"2", "Nối mệnh đề", "-(으)니까", "Vì nên", "", "", "", "Có", "비가 오니까", "Vì trời mưa"},
                {"1", "Thì hiện tại", "-아/어요", "Đuôi câu", "", "", "", "Không", "", ""}
        });

        var preview = service.previewGlobal(xlsx(file), null);

        assertEquals(2, preview.validCount());
        assertEquals(1, preview.duplicateCount());
        assertEquals(0, preview.errorCount());
        assertTrue(preview.hasExistingGroups());
        assertEquals(1, preview.existingGroupCount());
        assertEquals(1, preview.newGroupCount());
        assertTrue(preview.rows().get(0).duplicate());
        assertTrue(preview.rows().get(0).message().contains("Không import"));
        assertTrue(preview.rows().get(1).valid());
        assertTrue(preview.rows().get(1).groupExists());
        assertTrue(preview.rows().get(2).valid());
        assertFalse(preview.rows().get(2).groupExists());
    }

    @Test
    void confirmGlobalRequiresConfirmationBeforeMergingExistingGroupAndMergesWithoutDuplicating() {
        GrammarGroup existingGroup = groups.findById(7).orElseThrow();
        when(groups.findAllByOrderByLevelAscGroupNoAsc()).thenReturn(List.of(existingGroup));
        when(groups.findByLevelOrderByGroupNoAsc((short) 1)).thenReturn(List.of());
        GrammarGroup savedNewGroup = new GrammarGroup();
        savedNewGroup.setId(99);
        savedNewGroup.setLevel((short) 1);
        savedNewGroup.setGroupNo((short) 1);
        savedNewGroup.setNameVi("Thì hiện tại");
        when(groups.save(any(GrammarGroup.class))).thenReturn(savedNewGroup);

        var rowDup = new GrammarExcelService.GlobalImportRow(2, 2, "Nối mệnh đề", 7, true,
                "-고 싶다", "Muốn", "", "", "", false, "", "", true, false, "Hợp lệ");
        var rowMerge = new GrammarExcelService.GlobalImportRow(3, 2, "Nối mệnh đề", 7, true,
                "-(으)니까", "Vì nên", "", "", "", true, "", "", true, false, "Hợp lệ");
        var rowNewGroup = new GrammarExcelService.GlobalImportRow(4, 1, "Thì hiện tại", null, false,
                "-아/어요", "Đuôi câu", "", "", "", false, "", "", true, false, "Hợp lệ");

        // Chưa xác nhận -> phải báo lỗi yêu cầu xác nhận
        assertThrows(IllegalArgumentException.class, () -> service.confirmGlobalImport(
                new GrammarExcelService.GlobalConfirmRequest(List.of(rowMerge, rowNewGroup), false, false)));

        // Đã xác nhận gộp -> gộp vào nhóm ID 7, tạo mới nhóm TOPIK 1, bỏ qua mẫu -고 싶다 đã có
        var res = service.confirmGlobalImport(
                new GrammarExcelService.GlobalConfirmRequest(List.of(rowDup, rowMerge, rowNewGroup), true, false));

        assertEquals(2, res.createdGrammars());
        assertEquals(1, res.createdGroups());
        assertEquals(1, res.mergedGroups());
        assertEquals(1, res.skippedDuplicates());
        verify(groups, times(1)).save(any(GrammarGroup.class)); // Chỉ tạo nhóm mới TOPIK 1, không tạo trùng nhóm TOPIK 2
        verify(grammarService, times(2)).saveGrammar(any(GrammarForm.class));
    }
}
