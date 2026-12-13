package com.hottopik.entity.exam; // gói com.hottopik.entity.exam

// ===== ImportJobStatus: TRẠNG THÁI PHIÊN IMPORT =====
public enum ImportJobStatus { // enum
    VALIDATING, HAS_ERRORS, VALID, ACTIVATED, SUPERSEDED // đang kiểm tra, có lỗi, hợp lệ, đã kích hoạt, bị thay thế
}
