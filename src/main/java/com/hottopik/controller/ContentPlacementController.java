package com.hottopik.controller;

import com.hottopik.dto.UserDTO;
import com.hottopik.service.AdminSystemService;
import com.hottopik.service.PlacementService;
import org.springframework.beans.factory.annotation.Autowired;
import com.hottopik.service.exam.Actor;
import com.hottopik.service.exam.ExamDomainException;
import com.hottopik.util.AuthHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ===================================================================================
 * CONTENT PLACEMENT CONTROLLER – MÀN HÌNH CẤU HÌNH ĐỀ KIỂM TRA TRÌNH ĐỘ (sơ đồ 3.2.2, BF-06)
 * ===================================================================================
 * Content Manager chốt khung đề 10 Nghe + 10 Đọc: mỗi dạng câu lấy mấy câu.
 *  - GET  /content/placement : editor() – xem bảng cấu hình (Admin cũng xem được nhưng không sửa).
 *  - POST /content/placement : save()   – lưu khung đề (chỉ Content Manager).
 * Controller chỉ lo QUYỀN và đọc form; luật nằm ở PlacementRules, lưu CSDL ở PlacementService.
 */
@Controller
@RequestMapping("/content/placement")
public class ContentPlacementController {

    private final PlacementService placement;  // service xử lý nghiệp vụ Placement

    @Autowired(required = false)
    private AdminSystemService adminSystemService;  // ghi nhật ký thao tác (có thể null khi test)

    public ContentPlacementController(PlacementService placement) {
        this.placement = placement;
    }

    /**
     * [3.2.2 bước 1–12] Mở màn hình cấu hình đề.
     *  1. viewer(): chỉ Content Manager hoặc Admin mới vào được; người khác → denied().
     *  2. canEdit = true chỉ với Content Manager (Admin chỉ xem).
     *  3. placement.editor() trả bảng dạng câu, số câu đang chọn, số câu có sẵn trong ngân hàng.
     * @return trang content/placement/editor.html
     */
    @GetMapping
    public String editor(HttpSession session, Model model) {
        UserDTO user = viewer(session);
        if (user == null) return denied(session);
        model.addAttribute("currentUser", user);
        model.addAttribute("canEdit", Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()));
        model.addAttribute("pageTitle", "Đề kiểm tra trình độ");
        model.addAttribute("papers", placement.editor());
        return "content/placement/editor";
    }

    /**
     * [3.2.2 bước 13–26] Lưu khung đề khi Content Manager bấm "Lưu".
     *  1. Kiểm quyền: Admin bấm Lưu → báo "Chỉ Content Manager sửa được cấu trúc đề."
     *  2. Đọc mọi ô trên form thành bảng mã dạng → số câu. Ô gõ chữ ghi thành -1 để Service báo lỗi.
     *  3. placement.save(): kiểm luật 10 + 10 rồi xóa khung cũ, ghi khung mới (một transaction).
     *  4. Ghi nhật ký UPDATE_PLACEMENT; báo xanh "Đã lưu…" hoặc báo đỏ câu lỗi từ ExamDomainException.
     */
    @PostMapping
    public String save(@RequestParam String paper, HttpServletRequest request, HttpSession session, RedirectAttributes flash) {
        UserDTO user = viewer(session);
        if (user == null) return denied(session);
        if (!Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole())) {
            flash.addFlashAttribute("flashError", "Chỉ Content Manager sửa được cấu trúc đề.");
            return "redirect:/content/placement";
        }
        // Đọc từng ô trên form: tên ô = mã dạng câu, giá trị = số câu. Bỏ qua ô "paper" và ô trống.
        Map<String, Integer> counts = new LinkedHashMap<>();
        request.getParameterMap().forEach((key, values) -> {
            if ("paper".equals(key) || values.length == 0 || values[0].isBlank()) return;
            try {
                counts.put(key, Integer.parseInt(values[0]));
            } catch (NumberFormatException ignored) {
                counts.put(key, -1);  // ô không phải số → -1 để PlacementRules.normalize() báo lỗi
            }
        });
        try {
            // Gọi Service: sai luật sẽ ném ExamDomainException và nhảy xuống catch bên dưới
            placement.save(paper, counts);
            if (adminSystemService != null) {
                String summary = counts.entrySet().stream()
                        .filter(e -> e.getValue() != null && e.getValue() > 0)
                        .map(e -> e.getKey() + ": " + e.getValue())
                        .collect(java.util.stream.Collectors.joining(", "));
                adminSystemService.logAction(
                        user.getFullName(),
                        user.getRole(),
                        "UPDATE_PLACEMENT",
                        "PLACEMENT",
                        "Cập nhật cấu trúc Đề kiểm tra trình độ (" + paper + ")" + (summary.isEmpty() ? "" : ": " + summary),
                        "127.0.0.1",
                        "/content/placement"
                );
            }
            flash.addFlashAttribute("flashOk", "Đã lưu cấu trúc 10 Nghe + 10 Đọc.");
        } catch (ExamDomainException e) {
            flash.addFlashAttribute("flashError", e.getMessage());  // hiện câu báo lỗi đỏ, CSDL không bị đụng tới
        }
        return "redirect:/content/placement";
    }

    /**
     * Người đang đăng nhập nếu là Content Manager hoặc Admin; các vai trò khác (hoặc chưa đăng nhập) trả null.
     */
    private static UserDTO viewer(HttpSession session) {
        UserDTO user = AuthHelper.getLoggedInUser(session);
        if (user == null) return null;
        return Actor.ROLE_CONTENT.equalsIgnoreCase(user.getRole()) || Actor.ROLE_ADMIN.equalsIgnoreCase(user.getRole()) ? user : null;
    }

    /**
     * Không đủ quyền: chưa đăng nhập → /login; đăng nhập sai vai trò (ví dụ học viên) → /today.
     */
    private static String denied(HttpSession session) {
        return AuthHelper.getLoggedInUser(session) == null ? "redirect:/login" : "redirect:/today";
    }
}
