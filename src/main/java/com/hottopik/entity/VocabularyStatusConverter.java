package com.hottopik.entity; // gói com.hottopik.entity

import jakarta.persistence.AttributeConverter; // dùng AttributeConverter
import jakarta.persistence.Converter; // dùng Converter

// SQL Server có CK_vocabularies_status chỉ nhận ACTIVE/HIDDEN/DRAFT, trong khi app dùng INACTIVE
// cho trạng thái "ẩn". Ghi INACTIVE xuống DB vi phạm ràng buộc và làm transaction bị rollback-only.
// Converter này đổi INACTIVE thành HIDDEN khi ghi, và HIDDEN thành INACTIVE khi đọc.
// ===== VocabularyStatusConverter: CHUYỂN TRẠNG THÁI TỪ VỰNG GIỮA APP VÀ DB =====
// Gắn vào Vocabulary.status qua @Convert
@Converter // bộ chuyển đổi JPA
public class VocabularyStatusConverter implements AttributeConverter<String, String> { // String (app) <-> String (DB)

    private static final String APP_HIDDEN = "INACTIVE"; // giá trị "ẩn" trong app
    private static final String DB_HIDDEN = "HIDDEN"; // giá trị "ẩn" trong DB

    @Override // ghi đè hàm của lớp cha / interface
    // ===== APP -> DB =====
    public String convertToDatabaseColumn(String status) { // JPA gọi khi ghi
        return APP_HIDDEN.equalsIgnoreCase(status) ? DB_HIDDEN : status; // INACTIVE -> HIDDEN
    }

    @Override // ghi đè hàm của lớp cha / interface
    // ===== DB -> APP =====
    public String convertToEntityAttribute(String dbStatus) { // JPA gọi khi đọc
        return DB_HIDDEN.equalsIgnoreCase(dbStatus) ? APP_HIDDEN : dbStatus; // HIDDEN -> INACTIVE
    }
}
