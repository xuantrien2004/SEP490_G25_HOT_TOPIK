package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.dto.subscription.*; // DTO gói học, quyền lợi, form tạo / sửa / đổi giá
import com.hottopik.entity.subscription.*; // entity gói, phiên bản, quyền lợi, lịch sử giá, yêu cầu...
import com.hottopik.repository.subscription.*; // các repository gói học
import org.springframework.data.domain.Page; // trang kết quả
import org.springframework.data.domain.PageRequest; // yêu cầu phân trang
import org.springframework.data.domain.Sort; // sắp xếp
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.time.LocalDateTime; // mốc thời gian
import java.util.*; // List, Map, Set, Objects, Locale...
import java.util.function.Function; // Function.identity()
import java.util.stream.Collectors; // gom stream
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại

// ===== SubscriptionPlanService: GÓI HỌC =====
// Gọi từ SubscriptionController, HomeController (học viên), OperationSubscriptionController, BillingPageSupport (quản lý)
// Gói học: đọc cho học viên (chỉ gói ACTIVE) và quản lý gói cho Operation Manager
// (tạo nháp, sửa, đổi giá, đổi trạng thái trực tiếp; có ghi lịch sử giá và audit log).
@Service // Spring bean
public class SubscriptionPlanService { // khai báo class

    private final SubscriptionPlanRepository plans; // repo gói
    private final SubscriptionPlanVersionRepository versions; // repo phiên bản gói
    private final SubscriptionPlanFeatureRepository planFeatures; // repo quyền lợi theo phiên bản
    private final SubscriptionFeatureRepository features; // repo quyền lợi

    private final PlanPriceHistoryRepository priceHistory; // repo lịch sử giá
    private final PlanVersionService approval; // service phiên bản gói
    private final BillingAuditService audit; // audit log

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean SubscriptionPlanService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionPlanService(SubscriptionPlanRepository plans, SubscriptionPlanVersionRepository versions, // repo gói, phiên bản
                                   SubscriptionPlanFeatureRepository planFeatures, SubscriptionFeatureRepository features, // repo quyền lợi phiên bản, quyền lợi
                                   PlanPriceHistoryRepository priceHistory,
                                   PlanVersionService approval, BillingAuditService audit) { // approval = approval; audit = nhật ký
        this.plans = plans; // gán repo gói
        this.versions = versions; // gán repo phiên bản
        this.planFeatures = planFeatures; // gán repo quyền lợi phiên bản
        this.features = features; // gán repo quyền lợi

        this.priceHistory = priceHistory; // gán repo lịch sử giá
        this.approval = approval; // gán service phiên bản
        this.audit = audit; // gán audit
    }

    // ------------------------------------------------------------------ học viên

    // ===== GÓI ĐANG BÁN =====
    // Gọi từ SubscriptionController (/vip/pricing) và HomeController
    // Các gói đang bán (ACTIVE) kèm quyền lợi, theo thứ tự hiển thị.
    @Transactional(readOnly = true) // chỉ đọc
    public List<SubscriptionPlanDTO> getActivePlans() {
        return toDTOs(plans.findByStatusOrderBySortOrderAscIdAsc(SubscriptionPlanStatus.ACTIVE)); // SELECT gói ACTIVE rồi chuyển DTO qua toDTOs() → SubscriptionPlanService.toDTOs() dòng 312 → SubscriptionPlanRepository.findByStatusOrderBySortOrderAscIdAsc() dòng 27
    }

    // ===== CHI TIẾT 1 GÓI CHO HỌC VIÊN =====
    // Gọi từ SubscriptionController (trang checkout)
    // Chi tiết gói cho học viên: chỉ gói đang bán.
    @Transactional(readOnly = true) // chỉ đọc
    public SubscriptionPlanDTO getPlanDetail(Long id) { // id = gói
        SubscriptionPlan plan = plans.findById(id) // tìm gói
                .filter(p -> p.getStatus() == SubscriptionPlanStatus.ACTIVE) // chỉ gói ACTIVE
                .orElseThrow(() -> new NoSuchElementException("Gói học không tồn tại hoặc đã ngừng bán.")); // không có -> lỗi
        return toDTOs(List.of(plan)).get(0); // chuyển DTO → SubscriptionPlanService.toDTOs() dòng 312
    }

    // ===== QUYỀN LỢI ĐANG BẬT =====
    // Gọi từ SubscriptionController, UserSubscriptionService và getActivePremiumFeatures()
    // Quyền lợi đang bật, dùng cho bảng so sánh Free / Premium.
    @Transactional(readOnly = true) // chỉ đọc
    public List<PlanFeatureDTO> getActiveFeatures() {
        return features.findByActiveTrueOrderBySortOrderAscIdAsc().stream() // SELECT quyền lợi đang bật → SubscriptionFeatureRepository.findByActiveTrueOrderBySortOrderAscIdAsc() dòng 19
                .map(f -> new PlanFeatureDTO(f.getCode(), f.getName(), f.getDescription(), f.getTier().name(), null)) // chuyển sang PlanFeatureDTO
                .collect(Collectors.toList()); // danh sách
    }

    // ===== QUYỀN LỢI PREMIUM ĐANG BẬT =====
    // Gọi từ OperationSubscriptionController (form sửa gói)
    // Quyền lợi Premium đang bật (để chọn khi đề xuất thay đổi quyền lợi).
    @Transactional(readOnly = true) // chỉ đọc
    public List<PlanFeatureDTO> getActivePremiumFeatures() {
        return getActiveFeatures().stream().filter(PlanFeatureDTO::isPremiumOnly).collect(Collectors.toList()); // lọc quyền lợi Premium → SubscriptionPlanService.getActiveFeatures() dòng 75
    }

    // ------------------------------------------------------------------ quản lý

    // ===== TÌM GÓI (QUẢN LÝ) =====
    // Gọi từ OperationSubscriptionController
    // Tìm kiếm gói cho trang quản lý (từ khóa, trạng thái, phân trang).
    @Transactional(readOnly = true) // chỉ đọc
    public Page<SubscriptionPlanDTO> search(String keyword, SubscriptionPlanStatus status, int page, int size) { // keyword, status, page, size
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim(); // từ khoá đã trim
        Page<SubscriptionPlan> result = plans.search(kw, status, // query tìm kiếm → SubscriptionPlanRepository.search() dòng 39
                PageRequest.of(Math.max(page, 0), size, Sort.by("sortOrder").ascending().and(Sort.by("id")))); // phân trang, sắp theo thứ tự hiển thị
        List<SubscriptionPlanDTO> dtos = toDTOs(result.getContent()); // chuyển DTO → SubscriptionPlanService.toDTOs() dòng 312
        return new org.springframework.data.domain.PageImpl<>(dtos, result.getPageable(), result.getTotalElements()); // đóng gói lại thành Page
    }

    // ===== THỐNG KÊ GÓI =====
    // Gọi từ OperationSubscriptionController
    // Thống kê nhanh: tổng gói, đang bán, ngừng bán, yêu cầu chờ duyệt.
    @Transactional(readOnly = true) // chỉ đọc
    public Map<String, Long> summary() {
        Map<String, Long> m = new LinkedHashMap<>(); // map kết quả
        m.put("total", plans.count()); // tổng số gói
        m.put("active", plans.countByStatus(SubscriptionPlanStatus.ACTIVE)); // đang bán → SubscriptionPlanRepository.countByStatus() dòng 33
        m.put("stopped", plans.countByStatus(SubscriptionPlanStatus.INACTIVE) + plans.countByStatus(SubscriptionPlanStatus.ARCHIVED)); // ngừng bán + lưu trữ → SubscriptionPlanRepository.countByStatus() dòng 33

        return m; // trả map
    }

    // ===== 1 GÓI (QUẢN LÝ) =====
    // Gọi từ OperationSubscriptionController
    // Một gói bất kỳ trạng thái (cho trang quản lý).
    @Transactional(readOnly = true) // chỉ đọc
    public SubscriptionPlanDTO getForManagement(Long id) {
        return toDTOs(List.of(find(id))).get(0); // tìm gói qua find() rồi chuyển DTO → SubscriptionPlanService.toDTOs() dòng 312 → SubscriptionPlanService.find() dòng 293
    }

    // ===== TẤT CẢ GÓI =====
    // Gọi từ BillingPageSupport
    // Tất cả gói (cho bộ lọc).
    @Transactional(readOnly = true) // chỉ đọc
    public List<SubscriptionPlanDTO> getAllForManagement() {
        return toDTOs(plans.findAllByOrderBySortOrderAscIdAsc()); // SELECT mọi gói, chuyển DTO → SubscriptionPlanService.toDTOs() dòng 312 → SubscriptionPlanRepository.findAllByOrderBySortOrderAscIdAsc() dòng 30
    }

    // ===== TẠO GÓI NHÁP =====
    // Gọi từ OperationSubscriptionController (form tạo gói)
    // Tạo bản nháp gói Premium (mã gói không được trùng).
    @Transactional // giao dịch DB
    public SubscriptionPlan createDraft(CreatePlanRequest form, BillingActor actor) { // form = dữ liệu form, actor = Operation Manager
        String code = form.getCode().trim().toUpperCase(Locale.ROOT); // mã gói viết hoa
        if (plans.existsByCodeIgnoreCase(code)) throw new IllegalArgumentException("Mã gói \"" + code + "\" đã tồn tại."); // trùng mã -> lỗi → SubscriptionPlanRepository.existsByCodeIgnoreCase() dòng 24
        SubscriptionPlan plan = new SubscriptionPlan(); // gói mới
        plan.setCode(code); // mã
        plan.setTier(PlanTier.PREMIUM); // tier Premium
        plan.setName(form.getName().trim()); // tên
        plan.setDescription(blankToNull(form.getDescription())); // mô tả → SubscriptionPlanService.blankToNull() dòng 349
        plan.setPrice(form.getPrice()); // giá
        plan.setDurationDays(form.getDurationDays()); // số ngày
        plan.setFeatured(form.isFeatured()); // nổi bật
        plan.setSortOrder(form.getSortOrder()); // thứ tự
        plan.setStatus(SubscriptionPlanStatus.DRAFT); // trạng thái Nháp
        plan.setCreatedBy(actor.name()); // người tạo
        plan.setUpdatedBy(actor.name()); // người sửa
        plans.save(plan); // INSERT
        audit.log(actor, "CREATE_SUBSCRIPTION_PLAN", "SUBSCRIPTION_PLAN", plan.getId(), null, // ghi audit log → BillingAuditService.log() dòng 25
                plan.getPrice() + "đ/" + plan.getDurationDays() + " ngày", "Tạo bản nháp gói " + plan.getName() + " (" + code + ")"); // giá / số ngày, mô tả
        return plan; // trả gói
    }

    // ===== SỬA GÓI HỌC =====
    // Gọi từ OperationSubscriptionController (form sửa gói)
    // Operation Manager cập nhật thông tin gói học trực tiếp (không qua Admin phê duyệt).
    // Mọi thay đổi về giá được lưu vào lịch sử giá và ghi nhận trong Nhật ký kiểm toán.
    @Transactional // giao dịch DB
    public void updatePlan(Long id, UpdatePlanRequest form, BillingActor actor) {
        SubscriptionPlan plan = find(id); // tìm gói → SubscriptionPlanService.find() dòng 293
        Long oldPrice = plan.getPrice(); // giá cũ
        boolean priceChanged = !Objects.equals(oldPrice, form.getPrice()); // có đổi giá không

        plan.setName(form.getName().trim()); // tên
        plan.setDescription(blankToNull(form.getDescription())); // mô tả → SubscriptionPlanService.blankToNull() dòng 349
        plan.setPrice(form.getPrice()); // giá mới
        plan.setDurationDays(form.getDurationDays()); // số ngày
        plan.setFeatured(form.isFeatured()); // nổi bật
        plan.setSortOrder(form.getSortOrder()); // thứ tự
        plan.setUpdatedBy(actor.name()); // người sửa

        List<String> newCodes = mergeFeatureCodes(form.getFeatureCodes()); // quyền lợi: Free + Premium được chọn (mergeFeatureCodes) → SubscriptionPlanService.mergeFeatureCodes() dòng 299
        approval.createVersion(plan, newCodes, actor.name()); // tạo phiên bản gói mới qua PlanVersionService.createVersion() dòng 58
        plans.save(plan); // UPDATE gói

        if (priceChanged) { // có đổi giá
            PlanPriceHistory h = new PlanPriceHistory(); // bản ghi lịch sử giá
            h.setPlan(plan); // gói
            h.setPlanName(plan.getName()); // tên gói
            h.setOldPrice(oldPrice); // giá cũ
            h.setNewPrice(form.getPrice()); // giá mới
            h.setReason(form.getReason() != null && !form.getReason().isBlank() ? form.getReason().trim() : "Operation Manager cập nhật giá gói"); // lý do
            h.setRequestedBy(actor.name()); // người yêu cầu
            h.setApprovedBy(actor.name()); // người duyệt (chính OM)
            LocalDateTime now = PaymentDateTimeUtil.now(); // thời điểm → PaymentDateTimeUtil.now() dòng 23
            h.setRequestedAt(now); // thời điểm yêu cầu
            h.setApprovedAt(now); // thời điểm duyệt
            h.setEffectiveAt(now); // thời điểm hiệu lực
            priceHistory.save(h); // INSERT lịch sử giá
        }

        audit.log(actor, priceChanged ? "APPROVE_PRICE_CHANGE" : "UPDATE_SUBSCRIPTION_PLAN", "SUBSCRIPTION_PLAN", plan.getId(), // ghi audit log → BillingAuditService.log() dòng 25
                priceChanged ? String.valueOf(oldPrice) : null, // giá cũ
                priceChanged ? String.valueOf(form.getPrice()) : null, // giá mới
                "Operation Manager cập nhật thông tin gói " + plan.getName() + (form.getReason() != null && !form.getReason().isBlank() ? ". Lý do: " + form.getReason() : "")); // mô tả kèm lý do
    }

    // ===== MỞ BÁN GÓI NHÁP =====
    // Gọi từ OperationSubscriptionController
    // Kích hoạt mở bán gói học trực tiếp từ bản nháp.
    @Transactional // giao dịch DB
    public void submitDraft(Long id, String reason, BillingActor actor) { // id, lý do, người làm
        SubscriptionPlan plan = find(id); // tìm gói → SubscriptionPlanService.find() dòng 293
        plan.setStatus(SubscriptionPlanStatus.ACTIVE); // ACTIVE
        plan.setUpdatedBy(actor.name()); // người sửa
        if (plan.getCurrentVersionNo() <= 0) { // chưa có phiên bản
            approval.createVersion(plan, approval.defaultFeatureCodes(plan.getTier()), actor.name()); // tạo phiên bản đầu với quyền lợi mặc định → PlanVersionService.createVersion() dòng 58 → PlanVersionService.defaultFeatureCodes() dòng 36
        }
        plans.save(plan); // UPDATE

        audit.log(actor, "CREATE_SUBSCRIPTION_PLAN", "SUBSCRIPTION_PLAN", plan.getId(), null, // ghi audit log → BillingAuditService.log() dòng 25
                plan.getPrice() + "đ/" + plan.getDurationDays() + " ngày", // giá / số ngày
                "Operation Manager kích hoạt mở bán gói " + plan.getName() + (reason != null && !reason.isBlank() ? ". Lý do: " + reason : "")); // mô tả
    }

    // ===== ĐỔI GIÁ GÓI =====
    // Gọi từ OperationSubscriptionController
    // Thay đổi giá gói học trực tiếp; ghi nhận vào lịch sử giá và nhật ký kiểm toán.
    @Transactional // giao dịch DB
    public void requestPriceChange(Long id, ChangePriceRequest form, BillingActor actor) { // form = giá mới + lý do
        SubscriptionPlan plan = find(id); // tìm gói → SubscriptionPlanService.find() dòng 293
        if (Objects.equals(plan.getPrice(), form.getNewPrice())) { // giá mới bằng giá cũ
            throw new IllegalArgumentException("Giá mới không được bằng giá hiện tại."); // báo lỗi
        }
        Long oldPrice = plan.getPrice(); // giá cũ
        plan.setPrice(form.getNewPrice()); // đặt giá mới
        plan.setUpdatedBy(actor.name()); // người sửa
        approval.createVersion(plan, approval.currentFeatureCodes(plan), actor.name()); // tạo phiên bản mới giữ nguyên quyền lợi → PlanVersionService.createVersion() dòng 58 → PlanVersionService.currentFeatureCodes() dòng 46
        plans.save(plan); // UPDATE gói

        PlanPriceHistory h = new PlanPriceHistory(); // lịch sử giá
        h.setPlan(plan); // gói
        h.setPlanName(plan.getName()); // tên gói
        h.setOldPrice(oldPrice); // giá cũ
        h.setNewPrice(form.getNewPrice()); // giá mới
        h.setReason(form.getReason()); // lý do
        h.setRequestedBy(actor.name()); // người yêu cầu
        h.setApprovedBy(actor.name()); // người duyệt
        LocalDateTime now = PaymentDateTimeUtil.now(); // thời điểm → PaymentDateTimeUtil.now() dòng 23
        h.setRequestedAt(now); // yêu cầu
        h.setApprovedAt(now); // duyệt
        h.setEffectiveAt(now); // hiệu lực
        priceHistory.save(h); // INSERT

        audit.log(actor, "APPROVE_PRICE_CHANGE", "SUBSCRIPTION_PLAN", plan.getId(), // ghi audit log → BillingAuditService.log() dòng 25
                String.valueOf(oldPrice), String.valueOf(form.getNewPrice()), // giá cũ / mới
                "Operation Manager đổi giá gói " + plan.getName() + " từ " + oldPrice + "đ sang " + form.getNewPrice() + "đ. Lý do: " + form.getReason()); // mô tả
    }

    // ===== ĐỔI TRẠNG THÁI GÓI =====
    // Gọi từ OperationSubscriptionController
    // Kích hoạt / ngừng bán / lưu trữ gói trực tiếp; ghi nhận nhật ký kiểm toán.
    @Transactional // giao dịch DB
    public void requestStatusChange(Long id, PlanRequestType type, String reason, BillingActor actor) { // type = loại thao tác
        SubscriptionPlanStatus target = switch (type) { // trạng thái đích
            case ACTIVATE_PLAN -> SubscriptionPlanStatus.ACTIVE; // mở bán
            case DEACTIVATE_PLAN -> SubscriptionPlanStatus.INACTIVE; // ngừng bán
            case ARCHIVE_PLAN -> SubscriptionPlanStatus.ARCHIVED; // lưu trữ
            default -> throw new IllegalArgumentException("Loại yêu cầu không hợp lệ."); // loại khác -> lỗi
        };
        SubscriptionPlan plan = find(id); // tìm gói → SubscriptionPlanService.find() dòng 293
        plan.setStatus(target); // đặt trạng thái
        plan.setUpdatedBy(actor.name()); // người sửa
        plans.save(plan); // UPDATE

        audit.log(actor, type.name(), "SUBSCRIPTION_PLAN", plan.getId(), null, null, // ghi audit log → BillingAuditService.log() dòng 25
                "Operation Manager " + type.getLabel() + " cho gói " + plan.getName() + (reason != null && !reason.isBlank() ? ". Lý do: " + reason : "")); // mô tả kèm lý do
    }

    // ===== CÁC PHIÊN BẢN GÓI =====
    // Các phiên bản đã duyệt của gói, mới nhất trước.
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional(readOnly = true) // chỉ đọc
    public List<SubscriptionPlanVersion> getVersions(Long planId) {
        return versions.findByPlan_IdOrderByVersionNumberDesc(planId); // SELECT phiên bản theo gói → SubscriptionPlanVersionRepository.findByPlan_IdOrderByVersionNumberDesc() dòng 25
    }

    // ===== LỊCH SỬ GIÁ =====
    // Gọi từ BillingPageSupport
    // Lịch sử thay đổi giá (lọc theo gói nếu có).
    @Transactional(readOnly = true) // chỉ đọc
    public Page<PlanPriceHistory> getPriceHistory(Long planId, int page, int size) {
        return priceHistory.search(planId, PageRequest.of(Math.max(page, 0), size, Sort.by(Sort.Direction.DESC, "createdAt"))); // query phân trang, mới nhất trước → PlanPriceHistoryRepository.search() dòng 18
    }

    // ------------------------------------------------------------------ helpers

    // Hàm phụ: tìm gói, không có thì lỗi
    // [Luồng] Gọi từ: SubscriptionPlanService.getForManagement() dòng 121, SubscriptionPlanService.updatePlan() dòng 163, SubscriptionPlanService.submitDraft() dòng 206, SubscriptionPlanService.requestPriceChange() dòng 224, SubscriptionPlanService.requestStatusChange() dòng 264
    private SubscriptionPlan find(Long id) {
        return plans.findById(id).orElseThrow(() -> new NoSuchElementException("Không tìm thấy gói học.")); // SELECT theo id
    }

    // Hàm phụ: gộp quyền lợi. Gọi từ updatePlan()
    // Quyền lợi FREE luôn có trong gói Premium; form chỉ cho chọn các quyền lợi PREMIUM đang bật.
    private List<String> mergeFeatureCodes(List<String> selectedPremium) {
        Set<String> premiumActive = features.findByActiveTrueAndTierOrderBySortOrderAscIdAsc(PlanTier.PREMIUM).stream() // mã quyền lợi Premium đang bật → SubscriptionFeatureRepository.findByActiveTrueAndTierOrderBySortOrderAscIdAsc() dòng 22
                .map(SubscriptionFeature::getCode).collect(Collectors.toSet()); // tập mã
        List<String> result = new ArrayList<>(features.findByActiveTrueAndTierOrderBySortOrderAscIdAsc(PlanTier.FREE).stream() // bắt đầu bằng mọi quyền lợi Free đang bật → SubscriptionFeatureRepository.findByActiveTrueAndTierOrderBySortOrderAscIdAsc() dòng 22
                .map(SubscriptionFeature::getCode).toList()); // danh sách mã
        if (selectedPremium != null) { // có chọn Premium
            selectedPremium.stream().filter(premiumActive::contains).distinct().forEach(result::add); // chỉ thêm mã hợp lệ, không trùng
        }
        return result; // trả danh sách
    }

    // ===== Hàm phụ: GÓI -> DTO (KÈM QUYỀN LỢI VÀ YÊU CẦU CHỜ) =====
    // Gọi từ các hàm đọc phía trên
    private List<SubscriptionPlanDTO> toDTOs(List<SubscriptionPlan> list) {
        if (list.isEmpty()) return List.of(); // rỗng
        List<Long> ids = list.stream().map(SubscriptionPlan::getId).toList(); // id các gói
        Map<Long, SubscriptionPlanVersion> currentByPlan = versions.findCurrentByPlanIds(ids).stream() // phiên bản hiện tại của từng gói → SubscriptionPlanVersionRepository.findCurrentByPlanIds() dòng 19
                .collect(Collectors.toMap(v -> v.getPlan().getId(), Function.identity(), (a, b) -> a)); // map planId -> phiên bản
        Map<Long, List<PlanFeatureDTO>> featuresByVersion = new HashMap<>(); // versionId -> quyền lợi
        if (!currentByPlan.isEmpty()) { // có phiên bản
            for (SubscriptionPlanFeature pf : planFeatures.findActiveByVersionIds( // quyền lợi của các phiên bản → SubscriptionPlanFeatureRepository.findActiveByVersionIds() dòng 19
                    currentByPlan.values().stream().map(SubscriptionPlanVersion::getId).toList())) { // lấy theo id phiên bản
                featuresByVersion.computeIfAbsent(pf.getPlanVersion().getId(), k -> new ArrayList<>()) // gom theo phiên bản
                        .add(toFeature(pf.getFeature(), pf.getLimitValue())); // chuyển sang PlanFeatureDTO → SubscriptionPlanService.toFeature() dòng 343
            }
        }
        List<SubscriptionFeature> activeFeatures = features.findByActiveTrueOrderBySortOrderAscIdAsc(); // quyền lợi đang bật (dự phòng) → SubscriptionFeatureRepository.findByActiveTrueOrderBySortOrderAscIdAsc() dòng 19

        List<SubscriptionPlanDTO> out = new ArrayList<>(); // kết quả
        for (SubscriptionPlan p : list) { // duyệt gói
            SubscriptionPlanVersion v = currentByPlan.get(p.getId()); // phiên bản hiện tại
            List<PlanFeatureDTO> fs = v != null ? featuresByVersion.getOrDefault(v.getId(), List.of()) // quyền lợi theo phiên bản
                    : activeFeatures.stream().filter(f -> f.getTier() == PlanTier.FREE || p.isPremium()) // không có phiên bản: Free + (Premium nếu gói Premium)
                    .map(f -> toFeature(f, null)).toList(); // chuyển DTO → SubscriptionPlanService.toFeature() dòng 343

            out.add(new SubscriptionPlanDTO(p.getId(), p.getCode(), p.getName(), p.getDescription(), p.getTier().name(), // dựng SubscriptionPlanDTO
                    p.getPrice(), p.getDurationDays(), p.getStatus().name(), p.getStatus().getLabel(), p.isFeatured(), // giá, số ngày, trạng thái, nổi bật
                    p.getSortOrder(), p.getCurrentVersionNo(), p.getVersion(), p.getUpdatedAt(), p.getUpdatedBy(), fs));
        }
        return out; // trả danh sách
    }

    // Hàm phụ: quyền lợi -> DTO
    // [Luồng] Gọi từ: SubscriptionPlanService.toDTOs() dòng 322, 332
    private static PlanFeatureDTO toFeature(SubscriptionFeature f, Integer limit) {
        return new PlanFeatureDTO(f.getCode(), f.getName(), f.getDescription(), f.getTier().name(), limit); // dựng PlanFeatureDTO
    }

    // Hàm phụ: chuỗi trống -> null
    // [Luồng] Gọi từ: SubscriptionPlanService.createDraft() dòng 143, SubscriptionPlanService.updatePlan() dòng 168
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim(); // kiểm tra
    }


}
