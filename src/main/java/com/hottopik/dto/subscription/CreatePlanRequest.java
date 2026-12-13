package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

import jakarta.validation.constraints.*; // các class trong gói jakarta.validation.constraints
import lombok.Getter; // Lombok tạo getter
import lombok.Setter; // Lombok tạo setter

// ===== CreatePlanRequest: DỮ LIỆU FORM TẠO GÓI NHÁP =====
// Bind ở OperationSubscriptionController, truyền vào SubscriptionPlanService.createDraft()
// Operation Manager tạo bản nháp gói Premium mới.
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
public class CreatePlanRequest { // class form

    @NotBlank(message = "Mã gói không được để trống.") // bắt buộc nhập (báo: Mã gói không được để trống.)
    @Pattern(regexp = "^[A-Za-z0-9_]{2,40}$", message = "Mã gói chỉ gồm chữ, số, dấu gạch dưới (2–40 ký tự).") // phải khớp mẫu regex
    private String code; // mã gói (A-Z, 0-9, _)

    @NotBlank(message = "Tên gói không được để trống.") // bắt buộc nhập (báo: Tên gói không được để trống.)
    @Size(max = 100, message = "Tên gói tối đa 100 ký tự.") // giới hạn độ dài tối đa 100
    private String name; // tên

    @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự.") // giới hạn độ dài tối đa 1000
    private String description; // mô tả

    @NotNull(message = "Vui lòng nhập giá.") // bắt buộc nhập (báo: Vui lòng nhập giá.)
    @Positive(message = "Giá gói Premium phải lớn hơn 0.") // phải là số dương
    @Max(value = 1_000_000_000L, message = "Giá vượt quá giới hạn cho phép.") // giá trị lớn nhất 1.000.000.000
    private Long price; // giá (VND)

    @NotNull(message = "Vui lòng nhập thời hạn.") // bắt buộc nhập (báo: Vui lòng nhập thời hạn.)
    @Positive(message = "Thời hạn phải lớn hơn 0 ngày.") // phải là số dương
    @Max(value = 3650, message = "Thời hạn tối đa 3650 ngày.") // giá trị lớn nhất 3650
    private Integer durationDays; // số ngày hiệu lực

    private boolean featured; // gói nổi bật

    @PositiveOrZero(message = "Thứ tự hiển thị không được âm.") // phải >= 0
    private int sortOrder; // thứ tự hiển thị
}
