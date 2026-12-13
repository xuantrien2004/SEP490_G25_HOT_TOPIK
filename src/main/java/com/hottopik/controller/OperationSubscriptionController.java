// Gói chứa các Controller của hệ thống
package com.hottopik.controller;

// DTO người dùng đang đăng nhập
import com.hottopik.dto.UserDTO;
// Form đổi giá gói (giá mới, lý do)
import com.hottopik.dto.subscription.ChangePriceRequest;
// Form tạo gói mới (mã, tên, giá, số ngày, tính năng...)
import com.hottopik.dto.subscription.CreatePlanRequest;
// DTO gói học để hiển thị
import com.hottopik.dto.subscription.SubscriptionPlanDTO;
// Form sửa thông tin gói
import com.hottopik.dto.subscription.UpdatePlanRequest;

// Enum loại thao tác trạng thái gói (ACTIVATE_PLAN, DEACTIVATE_PLAN, ARCHIVE_PLAN...)
import com.hottopik.entity.subscription.PlanRequestType;
// Enum trạng thái gói (DRAFT, ACTIVE, INACTIVE, ARCHIVED...)
import com.hottopik.entity.subscription.SubscriptionPlanStatus;
// SubscriptionPlanService, UserSubscriptionService, BillingActor...
import com.hottopik.service.subscription.*;
// Tiện ích kiểm tra mã chống giả mạo request (CSRF)
import com.hottopik.util.CsrfGuard;
// Phiên đăng nhập
import jakarta.servlet.http.HttpSession;
// Bật kiểm tra ràng buộc (@NotBlank, @Min...) trên form
import jakarta.validation.Valid;
// Lỗi vi phạm ràng buộc DB (vd trùng mã gói)
import org.springframework.dao.DataIntegrityViolationException;
// Annotation định dạng ngày ISO (yyyy-MM-dd)
import org.springframework.format.annotation.DateTimeFormat;
// Response có mã HTTP + body (xuất Excel)
import org.springframework.http.ResponseEntity;
// Đánh dấu lớp là Spring MVC Controller
import org.springframework.stereotype.Controller;
// Model truyền dữ liệu sang template
import org.springframework.ui.Model;
// Kết quả kiểm tra form (@Valid)
import org.springframework.validation.BindingResult;
// @RequestMapping, @GetMapping, @PostMapping, @PathVariable, @RequestParam, @ModelAttribute
import org.springframework.web.bind.annotation.*;
// Gửi thông báo flash sang trang sau redirect
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

// Kiểu ngày (không có giờ)
import java.time.LocalDate;
// Lỗi "không tìm thấy" (gói không tồn tại)
import java.util.NoSuchElementException;
// Hàm không tham số trả về giá trị (dùng truyền thao tác vào act())
import java.util.function.Supplier;

// Controller Quản lý gói học & thanh toán của Operation Manager (cổng /operation).
// RoleSecurityInterceptor (config) chỉ cho Operation Manager vào /operation/**.
// Operation Manager thao tác trực tiếp (không có luồng chờ Admin phê duyệt);
// không có thao tác đánh dấu giao dịch thành công / sửa số tiền / xóa lịch sử / cấp Premium thủ công.
// Các trang dùng chung phần dựng dữ liệu ở BillingPageSupport (thuộc tính support)
@Controller
// Tiền tố URL chung
@RequestMapping("/operation")
public class OperationSubscriptionController { // khai báo class OperationSubscriptionController

    // Tên cổng truyền cho BillingPageSupport.prepare() để thanh bên hiện menu Operation
    private static final String PORTAL = "operation";

    // Service gói học (tìm kiếm, tạo, sửa, đổi giá, đổi trạng thái)
    private final SubscriptionPlanService planService;

    // Service gói của học viên (danh sách học viên Premium)
    private final UserSubscriptionService userSubscriptionService;
    // Lớp hỗ trợ dựng trang dùng chung (BillingPageSupport)
    private final BillingPageSupport support;

    // Constructor: Spring truyền các service vào
    // [Luồng] Constructor: Spring tự tạo bean OperationSubscriptionController và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public OperationSubscriptionController(SubscriptionPlanService planService,
                                           UserSubscriptionService userSubscriptionService, BillingPageSupport support) { // userSubscriptionService = service người dùng gói học; support = support
        // Gán service gói học
        this.planService = planService;

        // Gán service gói của học viên
        this.userSubscriptionService = userSubscriptionService;
        // Gán lớp hỗ trợ
        this.support = support;
    }

    // ------------------------------------------------------------------ danh sách gói

    // ===== DANH SÁCH GÓI HỌC =====
    // URL: GET /operation/subscriptions?q=...&status=...&page=... (menu "Quản lý gói học" ở thanh bên)
    // Trả về view operation/subscriptions.html: bảng gói (tìm kiếm, lọc, phân trang 10 dòng) + thống kê nhanh
    @GetMapping("/subscriptions") // ← gọi từ: templates/fragments/billing.html dòng 97, templates/operation/dashboard.html dòng 149, templates/operation/subscription-form.html dòng 24, templates/operation/subscription-form.html dòng 69 … (+1)
    public String list(@RequestParam(required = false) String q, @RequestParam(required = false) String status, // hàm list: danh sách (trả String)
                       @RequestParam(defaultValue = "0") int page, HttpSession session, Model model) { // page = tham số query / form (mặc định 0)
        // Gắn thuộc tính chung (người dùng, cổng, menu "plans", tiêu đề, mã CSRF) qua BillingPageSupport.prepare()
        support.prepare(session, model, PORTAL, "plans", "Quản lý gói học"); // → BillingPageSupport.prepare() dòng 65
        // Đổi chuỗi trạng thái thành enum (hàm parsePlanStatus cuối file); sai thì null = không lọc
        SubscriptionPlanStatus st = parsePlanStatus(status); // → OperationSubscriptionController.parsePlanStatus() dòng 508
        // Gọi SubscriptionPlanService.search(): tìm gói theo từ khóa + trạng thái, trang page, 10 dòng/trang
        model.addAttribute("plans", planService.search(q, st, page, 10)); // → SubscriptionPlanService.search() dòng 95
        // Gọi SubscriptionPlanService.summary(): số gói theo từng trạng thái
        model.addAttribute("summary", planService.summary()); // → SubscriptionPlanService.summary() dòng 107
        // Mọi trạng thái cho ô lọc
        model.addAttribute("planStatuses", SubscriptionPlanStatus.values());
        // Giữ lại từ khóa đã nhập
        model.addAttribute("q", q == null ? "" : q);
        // Giữ lại trạng thái đang lọc
        model.addAttribute("statusFilter", st == null ? "" : st.name());
        // Cho phép thao tác (không phải chế độ chỉ xem)
        model.addAttribute("readOnly", false);
        // Trả về template src/main/resources/templates/operation/subscriptions.html
        return "operation/subscriptions"; // → templates/operation/subscriptions.html
    }

    // ===== FORM TẠO BẢN NHÁP GÓI PREMIUM =====
    // URL: GET /operation/subscriptions/create (nút "Tạo gói" ở trang danh sách)
    @GetMapping("/subscriptions/create") // ← gọi từ: templates/operation/subscriptions.html dòng 33
    public String createForm(HttpSession session, Model model) { // hàm createForm: tạo form (trả String)
        // Thuộc tính chung
        support.prepare(session, model, PORTAL, "plans", "Tạo bản nháp gói học"); // → BillingPageSupport.prepare() dòng 65
        // Chưa có form (không phải quay lại sau lỗi) thì tạo form trống
        if (!model.containsAttribute("form")) model.addAttribute("form", new CreatePlanRequest());
        // Chế độ "create" để template hiện tiêu đề/nút tương ứng
        model.addAttribute("mode", "create");
        // Trả về template src/main/resources/templates/operation/subscription-form.html
        return "operation/subscription-form"; // → templates/operation/subscription-form.html
    }

    // ===== LƯU BẢN NHÁP GÓI =====
    // URL: POST /operation/subscriptions/create (nút "Lưu" ở subscription-form.html)
    // Gói ở trạng thái DRAFT, chưa bán cho đến khi Operation Manager kích hoạt (submitDraft)
    @PostMapping("/subscriptions/create") // ← gọi từ: templates/operation/subscription-form.html dòng 39
    public String create(@Valid @ModelAttribute("form") CreatePlanRequest form, BindingResult binding, // hàm create: tạo (trả String)
                         @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                         HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Thuộc tính chung; nhận lại người dùng hiện tại
        UserDTO user = support.prepare(session, model, PORTAL, "plans", "Tạo bản nháp gói học"); // → BillingPageSupport.prepare() dòng 65
        // Gọi CsrfGuard.isValid(): mã CSRF gửi lên phải khớp mã trong session; sai thì báo lỗi (hàm csrfFailed)
        if (!CsrfGuard.isValid(session, csrf)) return csrfFailed(ra, "/operation/subscriptions"); // → CsrfGuard.isValid() dòng 41 → OperationSubscriptionController.csrfFailed() dòng 499
        // Form vi phạm ràng buộc (@Valid trên CreatePlanRequest)
        if (binding.hasErrors()) {
            // Giữ chế độ tạo
            model.addAttribute("mode", "create");
            // Hiện lỗi đầu tiên
            model.addAttribute("errorMessage", binding.getAllErrors().get(0).getDefaultMessage());
            // Hiện lại form với dữ liệu đã nhập
            return "operation/subscription-form"; // → templates/operation/subscription-form.html
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SubscriptionPlanService.createDraft(): INSERT gói trạng thái DRAFT; BillingActor.of(user) = người thực hiện
            planService.createDraft(form, BillingActor.of(user)); // → SubscriptionPlanService.createDraft() dòng 136 → BillingActor.of() dòng 16
            // Thông báo thành công
            ra.addFlashAttribute("successMessage", "Đã tạo bản nháp gói \"" + form.getName() + "\". Gói chưa được bán cho đến khi bạn bấm Kích hoạt.");
            // Về danh sách, lọc sẵn các gói nháp
            return "redirect:/operation/subscriptions?status=DRAFT"; // → OperationSubscriptionController.list() dòng 91
        } catch (IllegalArgumentException | DataIntegrityViolationException e) { // nếu gặp lỗi IllegalArgumentException | DataIntegrityViolation…
            // Giữ chế độ tạo
            model.addAttribute("mode", "create");
            // Lỗi DB (trùng mã) -> "Mã gói đã tồn tại."; lỗi nghiệp vụ -> thông báo của service
            model.addAttribute("errorMessage", e instanceof DataIntegrityViolationException ? "Mã gói đã tồn tại." : e.getMessage());
            // Hiện lại form
            return "operation/subscription-form"; // → templates/operation/subscription-form.html
        }
    }

    // ===== FORM SỬA GÓI =====
    // URL: GET /operation/subscriptions/{id}/edit (nút "Sửa" trên dòng gói)
    @GetMapping("/subscriptions/{id}/edit") // ← gọi từ: templates/operation/subscriptions.html dòng 104
    public String editForm(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) { // hàm editForm: sửa form (trả String)
        // Thuộc tính chung
        support.prepare(session, model, PORTAL, "plans", "Chỉnh sửa gói học"); // → BillingPageSupport.prepare() dòng 65
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SubscriptionPlanService.getForManagement(): đọc gói id; không có thì ném NoSuchElementException
            SubscriptionPlanDTO plan = planService.getForManagement(id); // → SubscriptionPlanService.getForManagement() dòng 120
            // Lần đầu mở (không có form flash sau lỗi) -> điền form từ dữ liệu gói
            if (!model.containsAttribute("form")) {
                // Form sửa mới
                UpdatePlanRequest form = new UpdatePlanRequest();
                // Tên gói
                form.setName(plan.name());
                // Mô tả
                form.setDescription(plan.description());
                // Giá
                form.setPrice(plan.price());
                // Số ngày hiệu lực
                form.setDurationDays(plan.durationDays());
                // Có làm nổi bật trên bảng giá không
                form.setFeatured(plan.featured());
                // Thứ tự hiển thị
                form.setSortOrder(plan.sortOrder());
                // Danh sách mã tính năng của gói
                form.setFeatureCodes(plan.features().stream().map(f -> f.code()).toList());
                // Đưa form vào model
                model.addAttribute("form", form);
            }
            // Gói đang sửa (hiện trạng thái, mã gói)
            model.addAttribute("plan", plan);
            // Gọi SubscriptionPlanService.getActivePremiumFeatures(): các tính năng Premium để tick chọn
            model.addAttribute("premiumFeatures", planService.getActivePremiumFeatures()); // → SubscriptionPlanService.getActivePremiumFeatures() dòng 85
            // Chế độ "edit"
            model.addAttribute("mode", "edit");
            // Trả về template operation/subscription-form.html
            return "operation/subscription-form"; // → templates/operation/subscription-form.html
        } catch (NoSuchElementException e) { // nếu gặp lỗi NoSuchElementException
            // Không tìm thấy gói -> báo lỗi
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // Về danh sách
            return "redirect:/operation/subscriptions"; // → OperationSubscriptionController.list() dòng 91
        }
    }

    // ===== LƯU SỬA GÓI =====
    // URL: POST /operation/subscriptions/{id}/update (nút "Lưu" ở form sửa)
    // Service cập nhật trực tiếp thông tin gói
    @PostMapping("/subscriptions/{id}/update") // ← gọi từ: templates/operation/subscription-form.html dòng 77
    public String update(@PathVariable Long id, @Valid @ModelAttribute("form") UpdatePlanRequest form, BindingResult binding, // hàm update: cập nhật (trả String)
                         @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                         HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Thuộc tính chung; nhận người dùng hiện tại
        UserDTO user = support.prepare(session, model, PORTAL, "plans", "Chỉnh sửa gói học"); // → BillingPageSupport.prepare() dòng 65
        // Kiểm tra mã CSRF
        if (!CsrfGuard.isValid(session, csrf)) return csrfFailed(ra, "/operation/subscriptions"); // → CsrfGuard.isValid() dòng 41 → OperationSubscriptionController.csrfFailed() dòng 499
        // Form vi phạm ràng buộc
        if (binding.hasErrors()) {
            // Giữ dữ liệu đã nhập qua redirect
            ra.addFlashAttribute("form", form);
            // Lỗi đầu tiên
            ra.addFlashAttribute("errorMessage", binding.getAllErrors().get(0).getDefaultMessage());
            // Mở lại form sửa (editForm)
            return "redirect:/operation/subscriptions/" + id + "/edit"; // → OperationSubscriptionController.list() dòng 91
        }
        try { // bắt lỗi cho khối lệnh bên dưới
            // Gọi SubscriptionPlanService.updatePlan(): UPDATE thông tin gói + tính năng, ghi người thực hiện
            planService.updatePlan(id, form, BillingActor.of(user)); // → SubscriptionPlanService.updatePlan() dòng 162 → BillingActor.of() dòng 16
            // Thông báo thành công
            ra.addFlashAttribute("successMessage", "Đã cập nhật thông tin gói học thành công.");
            // Về danh sách
            return "redirect:/operation/subscriptions"; // → OperationSubscriptionController.list() dòng 91
        } catch (RuntimeException e) { // nếu gặp lỗi RuntimeException
            // Giữ dữ liệu đã nhập
            ra.addFlashAttribute("form", form);
            // Thông báo lỗi dễ hiểu (hàm friendly bên dưới)
            ra.addFlashAttribute("errorMessage", friendly(e)); // → OperationSubscriptionController.friendly() dòng 479
            // Mở lại form sửa
            return "redirect:/operation/subscriptions/" + id + "/edit"; // → OperationSubscriptionController.list() dòng 91
        }
    }

    // ===== KÍCH HOẠT MỞ BÁN GÓI TỪ BẢN NHÁP =====
    // URL: POST /operation/subscriptions/{id}/submit (nút "Kích hoạt" trên gói DRAFT)
    @PostMapping("/subscriptions/{id}/submit") // ← gọi từ: templates/operation/subscriptions.html dòng 109
    public String submitDraft(@PathVariable Long id, @RequestParam(required = false) String reason, // hàm submitDraft: gửi Draft (trả String)
                              @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                              HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Chạy thao tác qua hàm act() (kiểm tra CSRF, bắt lỗi, flash thông báo, về danh sách)
        return act(session, model, ra, csrf, () -> { // → OperationSubscriptionController.act() dòng 463
            // Gọi SubscriptionPlanService.submitDraft(): chuyển gói DRAFT sang ACTIVE (đang bán)
            planService.submitDraft(id, reason, actor(session, model)); // → SubscriptionPlanService.submitDraft() dòng 205 → OperationSubscriptionController.actor() dòng 456
            // Thông báo thành công
            return "Đã kích hoạt mở bán gói học thành công.";
        });
    }

    // ===== ĐỔI GIÁ GÓI =====
    // URL: POST /operation/subscriptions/{id}/change-price (hộp thoại "Đổi giá" ở trang danh sách)
    // Đổi giá trực tiếp và ghi vào lịch sử giá (dbo.plan_price_history)
    @PostMapping("/subscriptions/{id}/change-price") // ← gọi từ: templates/operation/subscriptions.html dòng 115
    public String changePrice(@PathVariable Long id, @Valid @ModelAttribute ChangePriceRequest form, BindingResult binding, // hàm changePrice: đổi giá (trả String)
                              @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                              HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Form đổi giá vi phạm ràng buộc (giá âm, thiếu lý do...)
        if (binding.hasErrors()) {
            // Lỗi đầu tiên
            ra.addFlashAttribute("errorMessage", binding.getAllErrors().get(0).getDefaultMessage());
            // Về danh sách
            return "redirect:/operation/subscriptions"; // → OperationSubscriptionController.list() dòng 91
        }
        // Chạy thao tác qua act()
        return act(session, model, ra, csrf, () -> { // → OperationSubscriptionController.act() dòng 463
            // Gọi SubscriptionPlanService.requestPriceChange(): cập nhật giá + ghi lịch sử giá
            planService.requestPriceChange(id, form, actor(session, model)); // → SubscriptionPlanService.requestPriceChange() dòng 223 → OperationSubscriptionController.actor() dòng 456
            // Thông báo thành công
            return "Đã cập nhật giá mới thành công và ghi nhận vào lịch sử giá.";
        });
    }

    // ===== MỞ BÁN LẠI GÓI ĐANG TẠM NGỪNG =====
    // URL: POST /operation/subscriptions/{id}/activate
    @PostMapping("/subscriptions/{id}/activate") // ← gọi từ: templates/operation/subscriptions.html dòng 119
    public String activate(@PathVariable Long id, @RequestParam(required = false) String reason, // hàm activate: activate (trả String)
                           @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                           HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Đổi trạng thái loại ACTIVATE_PLAN qua hàm statusRequest() bên dưới
        return statusRequest(id, PlanRequestType.ACTIVATE_PLAN, reason, csrf, session, model, ra); // → OperationSubscriptionController.statusRequest() dòng 317
    }

    // ===== NGỪNG BÁN GÓI =====
    // URL: POST /operation/subscriptions/{id}/deactivate
    @PostMapping("/subscriptions/{id}/deactivate") // ← gọi từ: templates/operation/subscriptions.html dòng 124
    public String deactivate(@PathVariable Long id, @RequestParam(required = false) String reason, // hàm deactivate: deactivate (trả String)
                             @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                             HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Đổi trạng thái loại DEACTIVATE_PLAN
        return statusRequest(id, PlanRequestType.DEACTIVATE_PLAN, reason, csrf, session, model, ra); // → OperationSubscriptionController.statusRequest() dòng 317
    }

    // ===== LƯU TRỮ (NGỪNG KINH DOANH) GÓI =====
    // URL: POST /operation/subscriptions/{id}/archive
    @PostMapping("/subscriptions/{id}/archive")
    public String archive(@PathVariable Long id, @RequestParam(required = false) String reason, // hàm archive: archive (trả String)
                          @RequestParam(value = CsrfGuard.PARAM, required = false) String csrf, // csrf = tham số query / form (không bắt buộc)
                          HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Đổi trạng thái loại ARCHIVE_PLAN
        return statusRequest(id, PlanRequestType.ARCHIVE_PLAN, reason, csrf, session, model, ra); // → OperationSubscriptionController.statusRequest() dòng 317
    }

    // Hàm phụ: đổi trạng thái gói theo loại thao tác type, dùng chung cho activate/deactivate/archive
    // [Luồng] Gọi từ: OperationSubscriptionController.activate() dòng 292, OperationSubscriptionController.deactivate() dòng 302, OperationSubscriptionController.archive() dòng 312
    private String statusRequest(Long id, PlanRequestType type, String reason, String csrf,
                                 HttpSession session, Model model, RedirectAttributes ra) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view; ra = thông báo flash qua redirect
        // Chạy thao tác qua act()
        return act(session, model, ra, csrf, () -> { // → OperationSubscriptionController.act() dòng 463
            // Gọi SubscriptionPlanService.requestStatusChange(): cập nhật trạng thái gói theo type
            planService.requestStatusChange(id, type, reason, actor(session, model)); // → SubscriptionPlanService.requestStatusChange() dòng 257 → OperationSubscriptionController.actor() dòng 456
            // Chọn thông báo thành công theo loại thao tác
            return switch (type) {
                // Mở bán lại
                case ACTIVATE_PLAN -> "Đã kích hoạt mở bán lại gói học.";
                // Ngừng bán
                case DEACTIVATE_PLAN -> "Đã ngừng bán gói học thành công.";
                // Lưu trữ
                case ARCHIVE_PLAN -> "Đã lưu trữ gói học thành công.";
                // Loại khác
                default -> "Đã cập nhật trạng thái gói học.";
            };
        });
    }

    // ===== LỊCH SỬ GIÁ CỦA 1 GÓI =====
    // URL: GET /operation/subscriptions/{id}/price-history (link "Lịch sử giá" trên dòng gói)
    @GetMapping("/subscriptions/{id}/price-history") // ← gọi từ: templates/operation/subscriptions.html dòng 129
    public String priceHistory(@PathVariable Long id, @RequestParam(defaultValue = "0") int page, HttpSession session, Model model) { // hàm priceHistory: giá lịch sử (trả String)
        // Thuộc tính chung, menu "priceHistory"
        support.prepare(session, model, PORTAL, "priceHistory", "Lịch sử thay đổi giá"); // → BillingPageSupport.prepare() dòng 65
        // Gọi BillingPageSupport.priceHistory(): lịch sử giá lọc theo gói id, 20 dòng/trang
        support.priceHistory(model, id, page); // → BillingPageSupport.priceHistory() dòng 158
        // Trả về template src/main/resources/templates/operation/price-history.html
        return "operation/price-history"; // → templates/operation/price-history.html
    }

    // ===== LỊCH SỬ GIÁ TẤT CẢ GÓI =====
    // URL: GET /operation/subscriptions/price-history?planId=... (menu "Lịch sử giá" ở thanh bên)
    @GetMapping("/subscriptions/price-history") // ← gọi từ: templates/fragments/billing.html dòng 100, templates/operation/dashboard.html dòng 151
    public String allPriceHistory(@RequestParam(required = false) Long planId, @RequestParam(defaultValue = "0") int page, // hàm allPriceHistory: tất cả giá lịch sử (trả String)
                                  HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Thuộc tính chung
        support.prepare(session, model, PORTAL, "priceHistory", "Lịch sử thay đổi giá"); // → BillingPageSupport.prepare() dòng 65
        // Lịch sử giá (planId null = mọi gói)
        support.priceHistory(model, planId, page); // → BillingPageSupport.priceHistory() dòng 158
        // Trả về template operation/price-history.html
        return "operation/price-history"; // → templates/operation/price-history.html
    }

    // ------------------------------------------------------------------ yêu cầu phê duyệt (đã bãi bỏ, chuyển hướng về danh sách)

    // Đã bỏ tác vụ Yêu cầu phê duyệt: URL cũ chuyển hướng về danh sách gói để link cũ không lỗi
    // [Luồng] URL: GET /operation/subscriptions/requests ← trình duyệt gọi trực tiếp (không thấy form/link nào trỏ tới)
    @GetMapping("/subscriptions/requests")
    public String requests() { // hàm requests: requests (trả String)
        // Về danh sách gói
        return "redirect:/operation/subscriptions"; // → OperationSubscriptionController.list() dòng 91
    }

    // URL cũ hủy yêu cầu phê duyệt: cũng chuyển về danh sách gói
    // [Luồng] URL: POST /operation/subscriptions/requests/{id}/cancel ← trình duyệt gọi trực tiếp (không thấy form/link nào trỏ tới)
    @PostMapping("/subscriptions/requests/{id}/cancel")
    public String cancelRequest() { // hàm cancelRequest: cancel yêu cầu (trả String)
        // Về danh sách gói
        return "redirect:/operation/subscriptions"; // → OperationSubscriptionController.list() dòng 91
    }

    // ------------------------------------------------------------------ giao dịch, Premium, doanh thu

    // ===== DANH SÁCH GIAO DỊCH SANDBOX =====
    // URL: GET /operation/transactions?q=&status=&planId=&from=&to=&page= (menu "Giao dịch")
    @GetMapping("/transactions") // ← gọi từ: templates/fragments/billing.html dòng 103, templates/operation/dashboard.html dòng 153
    public String transactions(@RequestParam(required = false) String q, @RequestParam(required = false) String status, // hàm transactions: giao dịch (trả String)
                               @RequestParam(required = false) Long planId, // planId = tham số query / form (không bắt buộc)
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, // tiếp câu lệnh của dòng trên
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, // tiếp câu lệnh của dòng trên
                               @RequestParam(defaultValue = "0") int page, HttpSession session, Model model) { // page = tham số query / form (mặc định 0)
        // Thuộc tính chung, menu "transactions"
        support.prepare(session, model, PORTAL, "transactions", "Giao dịch Sandbox"); // → BillingPageSupport.prepare() dòng 65
        // Gọi BillingPageSupport.transactions(): tìm giao dịch theo bộ lọc + thống kê nhanh
        support.transactions(model, q, status, planId, from, to, page); // → BillingPageSupport.transactions() dòng 84
        // Trả về template src/main/resources/templates/operation/transactions.html
        return "operation/transactions"; // → templates/operation/transactions.html
    }

    // ===== CHI TIẾT GIAO DỊCH =====
    // URL: GET /operation/transactions/{id} (bấm vào 1 dòng giao dịch)
    @GetMapping("/transactions/{id}")
    public String transactionDetail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) { // hàm transactionDetail: transaction chi tiết (trả String)
        // Thuộc tính chung
        support.prepare(session, model, PORTAL, "transactions", "Chi tiết giao dịch Sandbox"); // → BillingPageSupport.prepare() dòng 65
        // Gọi BillingPageSupport.transactionDetail(): nạp giao dịch + nhật ký callback VNPay; false nếu không có
        if (!support.transactionDetail(model, id)) { // → BillingPageSupport.transactionDetail() dòng 113
            // Không tìm thấy -> báo lỗi
            ra.addFlashAttribute("errorMessage", "Không tìm thấy giao dịch.");
            // Về danh sách giao dịch
            return "redirect:/operation/transactions"; // → OperationSubscriptionController.transactions() dòng 385
        }
        // Trả về template src/main/resources/templates/operation/transaction-detail.html
        return "operation/transaction-detail"; // → templates/operation/transaction-detail.html
    }

    // ===== HỌC VIÊN ĐANG DÙNG PREMIUM =====
    // URL: GET /operation/premium-users?page= (menu "Học viên Premium")
    @GetMapping("/premium-users") // ← gọi từ: templates/fragments/billing.html dòng 106, templates/operation/dashboard.html dòng 155
    public String premiumUsers(@RequestParam(defaultValue = "0") int page, HttpSession session, Model model) { // hàm premiumUsers: premium người dùng (trả String)
        // Thuộc tính chung
        support.prepare(session, model, PORTAL, "premiumUsers", "Học viên Premium"); // → BillingPageSupport.prepare() dòng 65
        // Gọi UserSubscriptionService.getActivePremiumUsers(): học viên có gói Premium còn hạn, 15 dòng/trang
        model.addAttribute("users", userSubscriptionService.getActivePremiumUsers(page, 15)); // → UserSubscriptionService.getActivePremiumUsers() dòng 294
        // Trả về template src/main/resources/templates/operation/premium-users.html
        return "operation/premium-users"; // → templates/operation/premium-users.html
    }

    // ===== BÁO CÁO DOANH THU SANDBOX =====
    // URL: GET /operation/revenue?range=&from=&to= (menu "Doanh thu")
    @GetMapping("/revenue") // ← gọi từ: templates/fragments/billing.html dòng 109, templates/operation/dashboard.html dòng 157
    public String revenue(@RequestParam(required = false) String range, // hàm revenue: revenue (trả String)
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, // tiếp câu lệnh của dòng trên
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, // tiếp câu lệnh của dòng trên
                          HttpSession session, Model model) { // session = phiên đăng nhập (session); model = dữ liệu đưa sang view
        // Thuộc tính chung
        support.prepare(session, model, PORTAL, "revenue", "Báo cáo doanh thu thử nghiệm – Sandbox"); // → BillingPageSupport.prepare() dòng 65
        // Gọi BillingPageSupport.revenue(): quy đổi khoảng thời gian + số liệu dashboard doanh thu
        support.revenue(model, range, from, to); // → BillingPageSupport.revenue() dòng 128
        // Trả về template src/main/resources/templates/operation/revenue.html
        return "operation/revenue"; // → templates/operation/revenue.html
    }

    // ===== XUẤT EXCEL DOANH THU =====
    // URL: GET /operation/revenue/export?range=&from=&to= (nút "Xuất Excel" ở trang doanh thu)
    @GetMapping("/revenue/export")
    public ResponseEntity<byte[]> exportRevenue(@RequestParam(required = false) String range, // hàm exportRevenue: xuất Revenue (trả ResponseEntity<byte[]>)
                                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, // tiếp câu lệnh của dòng trên
                                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) { // tiếp câu lệnh của dòng trên
        // Gọi BillingPageSupport.exportRevenue(): tạo file .xlsx và trả về để trình duyệt tải
        return support.exportRevenue(range, from, to); // → BillingPageSupport.exportRevenue() dòng 143
    }

    // ------------------------------------------------------------------ hàm phụ

    // Hàm phụ: lấy người thực hiện thao tác từ session, gói thành BillingActor (id, tên, vai trò) cho service ghi lịch sử
    // [Luồng] Gọi từ: OperationSubscriptionController.submitDraft() dòng 256, OperationSubscriptionController.changePrice() dòng 279, OperationSubscriptionController.statusRequest() dòng 322
    private BillingActor actor(HttpSession session, Model model) {
        // prepare() trả về người dùng; BillingActor.of() đóng gói lại
        return BillingActor.of(support.prepare(session, model, PORTAL, "plans", null)); // → BillingActor.of() dòng 16 → BillingPageSupport.prepare() dòng 65
    }

    // Hàm phụ: chạy 1 thao tác trên gói: kiểm tra CSRF, gắn thông báo thành công/lỗi rồi quay về danh sách gói
    // [Luồng] Gọi từ: OperationSubscriptionController.submitDraft() dòng 254, OperationSubscriptionController.changePrice() dòng 277, OperationSubscriptionController.statusRequest() dòng 320
    private String act(HttpSession session, Model model, RedirectAttributes ra, String csrf, Supplier<String> action) {
        // Mã CSRF sai -> báo phiên hết hạn
        if (!CsrfGuard.isValid(session, csrf)) return csrfFailed(ra, "/operation/subscriptions"); // → CsrfGuard.isValid() dòng 41 → OperationSubscriptionController.csrfFailed() dòng 499
        try { // bắt lỗi cho khối lệnh bên dưới
            // Chạy thao tác; chuỗi trả về là thông báo thành công
            ra.addFlashAttribute("successMessage", action.get());
        } catch (RuntimeException e) { // nếu gặp lỗi RuntimeException
            // Lỗi -> thông báo dễ hiểu
            ra.addFlashAttribute("errorMessage", friendly(e)); // → OperationSubscriptionController.friendly() dòng 479
        }
        // Về danh sách gói
        return "redirect:/operation/subscriptions";
    }

    // Hàm phụ: đổi exception thành thông báo dễ hiểu cho người dùng (không lộ stack trace)
    // [Luồng] Gọi từ: OperationSubscriptionController.update() dòng 241, OperationSubscriptionController.act() dòng 471
    static String friendly(RuntimeException e) {
        // Lỗi ràng buộc DB (trùng dữ liệu)
        if (e instanceof DataIntegrityViolationException) {
            return "Mã gói hoặc dữ liệu gói học bị trùng. Vui lòng kiểm tra lại."; // trả "Mã gói hoặc dữ liệu gói học bị trùng. Vui lòng k…
        }
        // Lỗi khóa lạc quan: bản ghi vừa bị người khác sửa (cột version thay đổi)
        if (e instanceof org.springframework.orm.ObjectOptimisticLockingFailureException) {
            return "Dữ liệu vừa được người khác cập nhật. Vui lòng tải lại trang và thử lại."; // trả "Dữ liệu vừa được người khác cập nhật. Vui lòng t…
        }
        // Lỗi nghiệp vụ do service ném ra có thông báo tiếng Việt sẵn -> dùng luôn
        if (e instanceof IllegalArgumentException || e instanceof IllegalStateException
                || e instanceof NoSuchElementException || e instanceof SecurityException) { // tiếp biểu thức của dòng trên
            return e.getMessage(); // trả kết quả của e.getMessage()
        }
        // Lỗi khác -> thông báo chung
        return "Có lỗi xảy ra, vui lòng thử lại.";
    }

    // Hàm phụ: báo lỗi CSRF (phiên hết hạn) rồi chuyển về URL back
    // [Luồng] Gọi từ: OperationSubscriptionController.create() dòng 137, OperationSubscriptionController.update() dòng 220, OperationSubscriptionController.act() dòng 465
    static String csrfFailed(RedirectAttributes ra, String back) {
        // Thông báo lỗi
        ra.addFlashAttribute("errorMessage", "Phiên làm việc đã hết hạn. Vui lòng tải lại trang và thử lại.");
        // Chuyển hướng
        return "redirect:" + back;
    }

    // Hàm phụ: đổi chuỗi thành enum SubscriptionPlanStatus; rỗng hoặc sai tên thì null (= không lọc)
    // [Luồng] Gọi từ: OperationSubscriptionController.list() dòng 96
    private static SubscriptionPlanStatus parsePlanStatus(String s) {
        try { // bắt lỗi cho khối lệnh bên dưới
            // Rỗng -> null; ngược lại tra enum theo tên
            return s == null || s.isBlank() ? null : SubscriptionPlanStatus.valueOf(s);
        } catch (IllegalArgumentException e) { // nếu gặp lỗi IllegalArgumentException
            // Tên không khớp -> null
            return null;
        }
    }

}
