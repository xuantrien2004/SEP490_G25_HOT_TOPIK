package com.hottopik.dto.subscription; // gói com.hottopik.dto.subscription

import jakarta.validation.constraints.Max; // kiểm tra giá trị lớn nhất
import jakarta.validation.constraints.NotBlank; // kiểm tra không trống
import jakarta.validation.constraints.NotNull; // kiểm tra không null
import jakarta.validation.constraints.Positive; // kiểm tra số dương
import jakarta.validation.constraints.Size; // kiểm tra độ dài
import lombok.Getter; // Lombok tạo getter
import lombok.Setter; // Lombok tạo setter

// ===== ChangePriceRequest: DỮ LIỆU FORM ĐỔI GIÁ GÓI =====
// Spring bind từ form ở OperationSubscriptionController, truyền vào SubscriptionPlanService.requestPriceChange()
// Form đổi giá gói (Operation Manager đổi trực tiếp, có ghi lịch sử giá).
@Getter // Lombok tạo getter
@Setter // Lombok tạo setter
public class ChangePriceRequest { // class form

    @NotNull(message = "Vui lòng nhập giá mới.") // bắt buộc nhập (báo: Vui lòng nhập giá mới.)
    @Positive(message = "Giá mới phải lớn hơn 0.") // phải là số dương
    @Max(value = 1_000_000_000L, message = "Giá vượt quá giới hạn cho phép.") // giá trị lớn nhất 1.000.000.000
    private Long newPrice; // giá mới

    @NotBlank(message = "Lý do thay đổi giá là bắt buộc.") // bắt buộc nhập (báo: Lý do thay đổi giá là bắt buộc.)
    @Size(max = 1000, message = "Lý do tối đa 1000 ký tự.") // giới hạn độ dài tối đa 1000
    private String reason; // lý do
}
