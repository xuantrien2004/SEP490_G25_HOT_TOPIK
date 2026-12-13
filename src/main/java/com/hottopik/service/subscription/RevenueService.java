package com.hottopik.service.subscription; // gói service gói học / thanh toán

import com.hottopik.dto.subscription.PaymentTransactionDTO; // DTO giao dịch hiển thị
import com.hottopik.dto.subscription.RevenueDashboardDTO; // DTO trang báo cáo doanh thu
import com.hottopik.entity.subscription.PaymentStatus; // enum trạng thái giao dịch
import com.hottopik.entity.subscription.PaymentTransaction; // entity giao dịch thanh toán
import com.hottopik.repository.subscription.PaymentTransactionRepository; // repo giao dịch
import com.hottopik.repository.subscription.UserSubscriptionRepository; // repo gói của học viên (đếm Premium)
import com.hottopik.util.PaymentDateTimeUtil; // thời điểm hiện tại
import org.apache.poi.ss.usermodel.*; // Apache POI (Workbook, Sheet, Row, Cell...)
import org.apache.poi.xssf.usermodel.XSSFWorkbook; // file .xlsx
import org.springframework.stereotype.Service; // Spring bean
import org.springframework.transaction.annotation.Transactional; // giao dịch DB

import java.io.ByteArrayOutputStream; // ghi file Excel vào bộ nhớ
import java.io.IOException; // lỗi ghi
import java.time.LocalDate; // ngày
import java.time.LocalDateTime; // mốc thời gian
import java.time.format.DateTimeFormatter; // định dạng ngày
import java.util.*; // List, Map, TreeMap, Comparator...

// ===== RevenueService: BÁO CÁO DOANH THU =====
// Gọi từ BillingPageSupport (trang doanh thu của Operation / Admin)
// Doanh thu MÔ PHỎNG: chỉ tính giao dịch VNPay Sandbox có trạng thái SUCCESS (đã xác minh qua IPN / QueryDR).
// Mỗi đơn chỉ có tối đa một giao dịch SUCCESS nên IPN gửi lặp không cộng trùng doanh thu.
@Service // Spring bean
public class RevenueService { // khai báo class

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM"); // nhãn ngày "dd/MM"
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy"); // nhãn tháng "MM/yyyy"
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy"); // định dạng ngày đầy đủ

    private final PaymentTransactionRepository transactions; // repo giao dịch
    private final UserSubscriptionRepository subscriptions; // repo gói học viên
    private final PaymentService paymentService; // service thanh toán (đổi giao dịch sang DTO)

    // ===== CONSTRUCTOR =====
    // [Luồng] Constructor: Spring tự tạo bean RevenueService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public RevenueService(PaymentTransactionRepository transactions, UserSubscriptionRepository subscriptions, // repo giao dịch, gói học viên
                          PaymentService paymentService) { // service thanh toán
        this.transactions = transactions; // gán repo giao dịch
        this.subscriptions = subscriptions; // gán repo gói
        this.paymentService = paymentService; // gán service thanh toán
    }

    // Khoảng thời gian theo bộ lọc: today, 7d, 30d, month, year, custom (from/to là ngày, to tính hết ngày).
    public record Range(String key, String label, LocalDateTime from, LocalDateTime to) {} // key, nhãn, từ, đến (không gồm)

    // ===== ĐỔI BỘ LỌC THÀNH KHOẢNG THỜI GIAN =====
    // Gọi từ BillingPageSupport
    // Đổi bộ lọc (today, 7d, 30d, month, year, custom) thành khoảng thời gian [from, to).
    public Range resolveRange(String key, LocalDate from, LocalDate to) { // key = bộ lọc, from / to = ngày tự chọn
        LocalDate today = PaymentDateTimeUtil.now().toLocalDate(); // hôm nay → PaymentDateTimeUtil.now() dòng 23
        String k = key == null ? "30d" : key; // mặc định 30 ngày
        return switch (k) { // theo bộ lọc
            case "today" -> new Range(k, "Hôm nay", today.atStartOfDay(), today.plusDays(1).atStartOfDay()); // hôm nay
            case "7d" -> new Range(k, "7 ngày gần nhất", today.minusDays(6).atStartOfDay(), today.plusDays(1).atStartOfDay()); // 7 ngày
            case "month" -> new Range(k, "Tháng này", today.withDayOfMonth(1).atStartOfDay(), today.plusDays(1).atStartOfDay()); // tháng này
            case "year" -> new Range(k, "Năm nay", today.withDayOfYear(1).atStartOfDay(), today.plusDays(1).atStartOfDay()); // năm nay
            case "custom" -> { // tự chọn
                LocalDate f = from == null ? today.minusDays(29) : from; // từ (mặc định 30 ngày trước)
                LocalDate t = to == null ? today : to; // đến (mặc định hôm nay)
                if (t.isBefore(f)) { LocalDate tmp = f; f = t; t = tmp; } // đảo nếu nhập ngược
                if (f.isBefore(t.minusYears(3))) f = t.minusYears(3); // tối đa 3 năm
                yield new Range(k, "Từ " + f.format(DATE) + " đến " + t.format(DATE), f.atStartOfDay(), t.plusDays(1).atStartOfDay()); // khoảng tự chọn
            }
            default -> new Range("30d", "30 ngày gần nhất", today.minusDays(29).atStartOfDay(), today.plusDays(1).atStartOfDay()); // mặc định 30 ngày
        };
    }

    // ===== SỐ LIỆU TRANG DOANH THU =====
    // Gọi từ BillingPageSupport và exportExcel()
    // Số liệu báo cáo: doanh thu mô phỏng, số giao dịch, theo gói, dữ liệu biểu đồ, giao dịch gần đây.
    @Transactional(readOnly = true) // chỉ đọc
    public RevenueDashboardDTO getDashboard(Range range) { // range = khoảng thời gian
        LocalDateTime now = PaymentDateTimeUtil.now(); // hiện tại → PaymentDateTimeUtil.now() dòng 23
        LocalDate today = now.toLocalDate(); // hôm nay
        List<PaymentTransaction> success = transactions.findSuccessBetween(range.from(), range.to()); // giao dịch SUCCESS trong khoảng → PaymentTransactionRepository.findSuccessBetween() dòng 68

        long revenueInRange = success.stream().mapToLong(t -> amount(t)).sum(); // tổng doanh thu trong khoảng → RevenueService.amount() dòng 190
        long count = success.size(); // số giao dịch
        Map<String, long[]> byPlan = new LinkedHashMap<>(); // tên gói -> [số đơn, doanh thu]
        for (PaymentTransaction t : success) { // duyệt giao dịch
            long[] acc = byPlan.computeIfAbsent(t.getOrder().getPlanNameSnapshot(), k -> new long[2]); // bộ đếm theo tên gói đã chốt
            acc[0]++; // tăng số đơn
            acc[1] += amount(t); // cộng doanh thu → RevenueService.amount() dòng 190
        }
        List<RevenueDashboardDTO.PlanRevenue> planRevenue = byPlan.entrySet().stream() // chuyển sang DTO theo gói
                .map(e -> new RevenueDashboardDTO.PlanRevenue(e.getKey(), e.getValue()[0], e.getValue()[1])) // tạo PlanRevenue
                .sorted(Comparator.comparingLong(RevenueDashboardDTO.PlanRevenue::revenue).reversed()) // sắp doanh thu giảm dần
                .toList(); // danh sách

        // Biểu đồ: theo ngày nếu khoảng <= 62 ngày, ngược lại theo tháng.
        boolean daily = java.time.Duration.between(range.from(), range.to()).toDays() <= 62; // theo ngày nếu <= 62 ngày, không thì theo tháng
        TreeMap<LocalDate, long[]> buckets = new TreeMap<>(); // mốc -> [doanh thu, số giao dịch]
        LocalDate cursor = range.from().toLocalDate(); // con trỏ ngày
        LocalDate end = range.to().toLocalDate(); // ngày kết thúc
        while (cursor.isBefore(end)) { // tạo sẵn mọi mốc (kể cả mốc 0)
            buckets.put(daily ? cursor : cursor.withDayOfMonth(1), new long[2]); // thêm mốc
            cursor = daily ? cursor.plusDays(1) : cursor.withDayOfMonth(1).plusMonths(1); // sang mốc kế
        }
        for (PaymentTransaction t : success) { // duyệt giao dịch
            LocalDate d = t.getPaidAt().toLocalDate(); // ngày thanh toán
            long[] b = buckets.computeIfAbsent(daily ? d : d.withDayOfMonth(1), k -> new long[2]); // mốc tương ứng
            b[0] += amount(t); // cộng doanh thu → RevenueService.amount() dòng 190
            b[1]++; // tăng số giao dịch
        }
        List<String> labels = new ArrayList<>(); // nhãn trục X
        List<Long> revenue = new ArrayList<>(); // dữ liệu doanh thu
        List<Long> counts = new ArrayList<>(); // dữ liệu số giao dịch
        buckets.forEach((d, v) -> { // duyệt mốc theo thứ tự
            labels.add(d.format(daily ? DAY : MONTH)); // nhãn
            revenue.add(v[0]); // doanh thu
            counts.add(v[1]); // số giao dịch
        });

        List<PaymentTransactionDTO> recent = paymentService.toDTOs(transactions.findTop10ByStatusOrderByPaidAtDesc(PaymentStatus.SUCCESS)); // 10 giao dịch thành công gần nhất (PaymentService.toDTOs) → PaymentService.toDTOs() dòng 652 → PaymentTransactionRepository.findTop10ByStatusOrderByPaidAtDesc() dòng 80
        return new RevenueDashboardDTO(range.label(), range.from().format(DATE), range.to().minusDays(1).format(DATE), // dựng DTO: nhãn khoảng, từ, đến
                nz(transactions.sumAllSuccessAmount()), revenueInRange, // tổng doanh thu mọi thời điểm, doanh thu trong khoảng → RevenueService.nz() dòng 196 → PaymentTransactionRepository.sumAllSuccessAmount() dòng 78
                nz(transactions.sumSuccessAmount(today.atStartOfDay(), today.plusDays(1).atStartOfDay())), // doanh thu hôm nay → RevenueService.nz() dòng 196 → PaymentTransactionRepository.sumSuccessAmount() dòng 73
                nz(transactions.sumSuccessAmount(today.withDayOfMonth(1).atStartOfDay(), today.plusDays(1).atStartOfDay())), // doanh thu tháng này → RevenueService.nz() dòng 196 → PaymentTransactionRepository.sumSuccessAmount() dòng 73
                count, count, subscriptions.countValidUsers(now), count == 0 ? 0 : revenueInRange / count, // số giao dịch, số Premium đang dùng, giá trị trung bình → UserSubscriptionRepository.countValidUsers() dòng 52
                planRevenue, labels, revenue, counts, recent); // theo gói, biểu đồ, giao dịch gần đây
    }

    // ===== XUẤT EXCEL BÁO CÁO =====
    // Gọi từ BillingPageSupport (nút Xuất Excel)
    // Xuất Excel báo cáo doanh thu mô phỏng.
    @Transactional(readOnly = true) // chỉ đọc
    public byte[] exportExcel(Range range) { // range = khoảng thời gian; trả byte[] file .xlsx
        RevenueDashboardDTO d = getDashboard(range); // số liệu báo cáo → RevenueService.getDashboard() dòng 75
        List<PaymentTransaction> success = transactions.findSuccessBetween(range.from(), range.to()); // giao dịch thành công → PaymentTransactionRepository.findSuccessBetween() dòng 68
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // tạo workbook trong bộ nhớ
            CellStyle bold = wb.createCellStyle(); // kiểu chữ đậm
            Font f = wb.createFont(); // font
            f.setBold(true); // đậm
            bold.setFont(f); // gắn font
            Sheet s = wb.createSheet("Doanh thu Sandbox"); // sheet
            int r = 0; // con trỏ dòng
            cell(s, r++, bold, "BÁO CÁO DOANH THU THỬ NGHIỆM – VNPAY SANDBOX (KHÔNG PHẢI DOANH THU THẬT)"); // tiêu đề → RevenueService.cell() dòng 169
            cell(s, r++, null, "Khoảng thời gian: " + d.rangeLabel() + " (" + d.fromText() + " – " + d.toText() + ")"); // khoảng thời gian → RevenueService.cell() dòng 169
            cell(s, r++, null, "Xuất lúc: " + PaymentDateTimeUtil.display(PaymentDateTimeUtil.now())); // thời điểm xuất → RevenueService.cell() dòng 169 → PaymentDateTimeUtil.display() dòng 49 → PaymentDateTimeUtil.now() dòng 23
            r++; // dòng trống
            row(s, r++, bold, "Chỉ số", "Giá trị (VND)"); // tiêu đề bảng chỉ số → RevenueService.row() dòng 177
            row(s, r++, null, "Doanh thu mô phỏng trong kỳ", d.revenueInRange()); // doanh thu trong kỳ → RevenueService.row() dòng 177
            row(s, r++, null, "Số giao dịch thành công", d.successCountInRange()); // số giao dịch → RevenueService.row() dòng 177
            row(s, r++, null, "Giá trị trung bình mỗi đơn", d.averageOrderValue()); // giá trị trung bình → RevenueService.row() dòng 177
            row(s, r++, null, "Tổng doanh thu mô phỏng (từ trước đến nay)", d.totalRevenueAllTime()); // tổng doanh thu → RevenueService.row() dòng 177
            row(s, r++, null, "Học viên Premium đang hoạt động", d.activePremiumUsers()); // số Premium đang dùng → RevenueService.row() dòng 177
            r++; // dòng trống
            row(s, r++, bold, "Gói học", "Số gói bán thử nghiệm", "Doanh thu mô phỏng (VND)"); // tiêu đề bảng theo gói → RevenueService.row() dòng 177
            for (RevenueDashboardDTO.PlanRevenue p : d.byPlan()) row(s, r++, null, p.planName(), p.count(), p.revenue()); // từng gói → RevenueService.row() dòng 177
            r++; // dòng trống
            row(s, r++, bold, "Mã đơn", "Mã giao dịch VNPay", "Gói học", "Số tiền (VND)", "Thời gian thanh toán", "Môi trường"); // tiêu đề bảng giao dịch → RevenueService.row() dòng 177
            for (PaymentTransaction t : success) { // duyệt giao dịch
                row(s, r++, null, t.getOrder().getOrderCode(), t.getProviderTransactionNo(), t.getOrder().getPlanNameSnapshot(), // mã đơn, mã VNPay, gói → RevenueService.row() dòng 177
                        amount(t), PaymentDateTimeUtil.display(t.getPaidAt()), t.getPaymentEnvironment()); // số tiền, thời gian, môi trường → RevenueService.amount() dòng 190 → PaymentDateTimeUtil.display() dòng 49
            }
            for (int i = 0; i < 6; i++) s.setColumnWidth(i, 28 * 256); // độ rộng cột
            wb.write(out); // ghi workbook
            return out.toByteArray(); // trả byte[]
        } catch (IOException e) { // lỗi ghi
            throw new IllegalStateException("Không xuất được báo cáo Excel.", e); // báo lỗi
        }
    }

    // Hàm phụ: ghi 1 ô chữ ở cột A
    // [Luồng] Gọi từ: RevenueService.exportExcel() dòng 140, 141, 142
    private static void cell(Sheet s, int r, CellStyle style, String value) {
        Cell c = s.createRow(r).createCell(0); // tạo dòng + ô
        c.setCellValue(value); // giá trị
        if (style != null) c.setCellStyle(style); // kiểu chữ
    }

    // Hàm phụ: ghi 1 dòng nhiều ô
    // [Luồng] Gọi từ: RevenueService.exportExcel() dòng 144, 145, 146 …
    private static void row(Sheet s, int r, CellStyle style, Object... values) {
        Row row = s.createRow(r); // tạo dòng
        for (int i = 0; i < values.length; i++) { // duyệt giá trị
            Cell c = row.createCell(i); // tạo ô
            Object v = values[i]; // giá trị
            if (v instanceof Number n) c.setCellValue(n.doubleValue()); // số thì ghi dạng số
            else c.setCellValue(v == null ? "" : v.toString()); // còn lại ghi chữ
            if (style != null) c.setCellStyle(style); // kiểu chữ
        }
    }

    // Hàm phụ: số tiền giao dịch (đã trả, không có thì dự kiến)
    // [Luồng] Gọi từ: RevenueService.getDashboard() dòng 80, 86, 105, RevenueService.exportExcel() dòng 157
    private static long amount(PaymentTransaction t) {
        return t.getPaidAmount() != null ? t.getPaidAmount() : t.getExpectedAmount(); // chọn số tiền
    }

    // Hàm phụ: null -> 0
    // [Luồng] Gọi từ: RevenueService.getDashboard() dòng 119, 120, 121
    private static long nz(Long v) {
        return v == null ? 0 : v; // đổi
    }
}
