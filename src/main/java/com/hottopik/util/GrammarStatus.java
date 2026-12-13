
package com.hottopik.util; // gói tiện ích

// ===== GrammarStatus: TRẠNG THÁI NGỮ PHÁP =====
// Gọi từ ContentPortalController (hiển thị / kiểm tra trạng thái ngữ pháp)
public enum GrammarStatus { // enum

    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    DRAFT("Bản nháp"), // bản nháp
    ACTIVE("Đang hoạt động"), // đang hiển thị cho học viên
    HIDDEN("Đã ẩn"); // đã ẩn

    private final String displayName; // tên hiển thị tiếng Việt

    GrammarStatus(String displayName) { // constructor enum
        this.displayName = displayName; // gán tên hiển thị
    }

    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public String getDisplayName() { // getter tên hiển thị
        return displayName; // trả tên
    }

    // Lấy tên hiển thị theo mã trạng thái
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public static String getDisplayName(String status) { // status = mã trạng thái dạng chuỗi
        if (status == null || status.isBlank()) { // trống
            return "Không xác định"; // không xác định
        }

        try { // thử
            return GrammarStatus.valueOf( // đổi chuỗi sang enum
                    status.trim().toUpperCase() // trim + viết hoa
            ).getDisplayName(); // lấy tên hiển thị
        } catch (IllegalArgumentException e) { // mã lạ
            return "Không xác định"; // không xác định
        }
    }

    // Kiểm tra trạng thái có hợp lệ không
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public static boolean isValid(String status) { // status = mã trạng thái
        if (status == null || status.isBlank()) { // trống
            return false; // không hợp lệ
        }

        try { // thử
            GrammarStatus.valueOf( // đổi sang enum
                    status.trim().toUpperCase() // trim + viết hoa
            );
            return true; // hợp lệ
        } catch (IllegalArgumentException e) { // mã lạ
            return false; // không hợp lệ
        }
    }
}
