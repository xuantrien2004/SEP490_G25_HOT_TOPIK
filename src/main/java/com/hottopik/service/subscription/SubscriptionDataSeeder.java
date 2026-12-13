package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.entity.subscription.*; // entity gói học, quyền lợi, tier, trạng thái
import com.hottopik.repository.subscription.SubscriptionFeatureRepository; // repo quyền lợi
import com.hottopik.repository.subscription.SubscriptionPlanRepository; // repo gói học
import lombok.extern.slf4j.Slf4j; // Lombok tạo logger
import org.springframework.boot.context.event.ApplicationReadyEvent; // sự kiện app khởi động xong
import org.springframework.context.event.EventListener; // lắng nghe sự kiện
import org.springframework.core.annotation.Order; // thứ tự chạy listener
import org.springframework.stereotype.Service; // Spring bean

// ===== SubscriptionDataSeeder: DỮ LIỆU GÓI HỌC BAN ĐẦU =====
// Spring tự gọi seed() khi ứng dụng khởi động
// Dữ liệu ban đầu (chỉ thêm khi chưa có, không ghi đè dữ liệu do quản trị chỉnh sửa).
// Quyền lợi được đối chiếu với code hiện tại: chỉ bật những quyền lợi đã triển khai. Các quyền lợi Premium
// trong yêu cầu nhưng chưa có trong hệ thống (đề Premium, AI hạn mức cao, giải thích nâng cao, thống kê chi tiết)
// được seed ở trạng thái TẮT để không quảng cáo tính năng chưa có.
// Giá dưới đây là giá mẫu phục vụ demo/kiểm thử; sau khi seed, Operation Manager đổi giá ở trang quản lý gói (có ghi lịch sử giá).
@Slf4j // tạo logger
@Service // Spring bean
public class SubscriptionDataSeeder { // khai báo class

    private final SubscriptionPlanRepository plans; // repo gói học
    private final SubscriptionFeatureRepository features; // repo quyền lợi
    private final PlanVersionService approval; // service phiên bản gói (tạo phiên bản đầu)

    // [Luồng] Constructor: Spring tự tạo bean SubscriptionDataSeeder và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public SubscriptionDataSeeder(SubscriptionPlanRepository plans, SubscriptionFeatureRepository features, // Spring truyền repo
                                  PlanVersionService approval) { // và service phiên bản
        this.plans = plans; // gán repo gói
        this.features = features; // gán repo quyền lợi
        this.approval = approval; // gán service
    }

    // ===== SEED KHI KHỞI ĐỘNG =====
    // Không bọc chung một transaction: lỗi ở đây chỉ được ghi log, không làm ứng dụng khởi động thất bại.
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @EventListener(ApplicationReadyEvent.class) // chạy khi app sẵn sàng
    @Order(10) // thứ tự 10
    public void seed() { // hàm seed
        try { // lỗi không làm hỏng khởi động
            feature("VOCABULARY", "Học từ vựng TOPIK 1–6", "Học từ vựng theo chủ đề, nghe phát âm và ôn tập.", PlanTier.FREE, true, 10); // quyền lợi từ vựng (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("GRAMMAR", "Học ngữ pháp TOPIK 1–6", "Học mẫu ngữ pháp kèm ví dụ, lưu ngữ pháp vào sổ tay.", PlanTier.FREE, true, 20); // ngữ pháp (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("HANJA", "Học từ Hán Hàn", "Học gốc Hán và từ vựng Hán Hàn liên quan.", PlanTier.FREE, true, 30); // Hán Hàn (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("PRACTICE", "Luyện tập theo dạng câu hỏi", "Luyện các dạng câu hỏi Nghe – Đọc – Viết.", PlanTier.FREE, true, 40); // luyện tập (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("PLACEMENT_TEST", "Bài kiểm tra đầu vào", "Xác định trình độ hiện tại.", PlanTier.FREE, true, 50); // kiểm tra đầu vào (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("ROADMAP", "Lộ trình học tập cá nhân", "Lộ trình theo mục tiêu và thời gian học mỗi ngày.", PlanTier.FREE, true, 60); // lộ trình (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("MOCK_EXAM", "Làm đề thi thử", "Làm đề thi thử TOPIK và xem kết quả.", PlanTier.FREE, true, 70); // đề thi thử (Free) → SubscriptionDataSeeder.feature() dòng 69
            feature("TEACHER_WRITING_REVIEW", "Gửi bài Viết cho Giáo viên chấm", // gửi bài Viết cho giáo viên (Premium) → SubscriptionDataSeeder.feature() dòng 69
                    "Gửi bài Viết (câu 51–54) cho Giáo viên chấm và nhận nhận xét.", PlanTier.PREMIUM, true, 100); // mô tả
            // Chưa triển khai trong hệ thống hiện tại -> tắt, không hiển thị.
            feature("PREMIUM_EXAMS", "Kho đề thi Premium", "Chưa triển khai.", PlanTier.PREMIUM, false, 110); // đề Premium (tắt) → SubscriptionDataSeeder.feature() dòng 69
            feature("AI_QUOTA_PLUS", "Hạn mức AI cao hơn", "Chưa triển khai (hệ thống chưa có chức năng AI cho học viên).", PlanTier.PREMIUM, false, 120); // AI hạn mức cao (tắt) → SubscriptionDataSeeder.feature() dòng 69
            feature("ADVANCED_EXPLANATIONS", "Giải thích đáp án nâng cao", "Chưa triển khai.", PlanTier.PREMIUM, false, 130); // giải thích nâng cao (tắt) → SubscriptionDataSeeder.feature() dòng 69
            feature("ADVANCED_STATS", "Thống kê học tập chi tiết", "Chưa triển khai.", PlanTier.PREMIUM, false, 140); // thống kê chi tiết (tắt) → SubscriptionDataSeeder.feature() dòng 69

            plan("FREE", "Free", "Học miễn phí các chức năng cơ bản của HOT TOPIK.", PlanTier.FREE, 0L, null, false, 0); // gói Free → SubscriptionDataSeeder.plan() dòng 83
            plan("PREMIUM_1M", "Premium 1 tháng", "Phù hợp ôn cấp tốc trước kỳ thi.", PlanTier.PREMIUM, 99_000L, 30, false, 10); // Premium 1 tháng → SubscriptionDataSeeder.plan() dòng 83
            plan("PREMIUM_3M", "Premium 3 tháng", "Lựa chọn phổ biến cho một kỳ ôn thi.", PlanTier.PREMIUM, 249_000L, 90, true, 20); // Premium 3 tháng (nổi bật) → SubscriptionDataSeeder.plan() dòng 83
            plan("PREMIUM_6M", "Premium 6 tháng", "Ôn luyện dài hạn, tiết kiệm hơn.", PlanTier.PREMIUM, 449_000L, 180, false, 30); // Premium 6 tháng → SubscriptionDataSeeder.plan() dòng 83
            plan("PREMIUM_12M", "Premium 12 tháng", "Đồng hành cả năm, chi phí mỗi tháng thấp nhất.", PlanTier.PREMIUM, 799_000L, 365, false, 40); // Premium 12 tháng → SubscriptionDataSeeder.plan() dòng 83
        } catch (Exception e) { // lỗi seed
            log.warn("Không seed được dữ liệu gói học: {}", e.getMessage()); // chỉ cảnh báo
        }
    }

    // Hàm phụ: thêm 1 quyền lợi nếu chưa có
    // [Luồng] Gọi từ: SubscriptionDataSeeder.seed() dòng 42, 43, 44 …
    private void feature(String code, String name, String description, PlanTier tier, boolean active, int sort) {
        if (features.findByCode(code).isPresent()) return; // đã có mã thì bỏ qua → SubscriptionFeatureRepository.findByCode() dòng 16
        SubscriptionFeature f = new SubscriptionFeature(); // quyền lợi mới
        f.setCode(code); // mã
        f.setName(name); // tên
        f.setDescription(description); // mô tả
        f.setTier(tier); // tier Free / Premium
        f.setActive(active); // bật / tắt
        f.setSortOrder(sort); // thứ tự
        features.save(f); // INSERT
    }

    // Hàm phụ: thêm 1 gói học nếu chưa có
    // [Luồng] Gọi từ: SubscriptionDataSeeder.seed() dòng 57, 58, 59 …
    private void plan(String code, String name, String description, PlanTier tier, long price, Integer days,
                      boolean featured, int sort) { // nổi bật, thứ tự
        if (plans.findByCode(code).isPresent()) return; // đã có mã thì bỏ qua → SubscriptionPlanRepository.findByCode() dòng 21
        SubscriptionPlan p = new SubscriptionPlan(); // gói mới
        p.setCode(code); // mã
        p.setName(name); // tên
        p.setDescription(description); // mô tả
        p.setTier(tier); // tier
        p.setPrice(price); // giá
        p.setDurationDays(days); // số ngày (Free = null)
        p.setFeatured(featured); // nổi bật
        p.setSortOrder(sort); // thứ tự
        p.setStatus(SubscriptionPlanStatus.ACTIVE); // ACTIVE
        p.setCreatedBy("Hệ thống (seed)"); // người tạo
        p.setUpdatedBy("Hệ thống (seed)"); // người sửa
        plans.saveAndFlush(p); // INSERT ngay để có id
        approval.createVersion(p, null, "Hệ thống (seed)"); // tạo phiên bản đầu tiên qua PlanVersionService.createVersion() dòng 58
        plans.save(p); // UPDATE gói
    }
}
