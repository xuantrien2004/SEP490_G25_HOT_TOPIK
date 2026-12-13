package com.hottopik.dto; // gói com.hottopik.dto

import java.time.LocalDateTime; // ngày giờ
import java.time.format.DateTimeFormatter; // định dạng ngày giờ

// ===== VocabularyDTO: TỪ VỰNG CHO GIAO DIỆN =====
// Dùng ở VocabularyService, ContentVocabularyController, TheoryController
public class    VocabularyDTO { // class DTO
    private Long id; // id (khoá chính)
    private String word;            // Từ tiếng Hàn
    private String romanization;     // Phiên âm Latin
    private String meaning;          // Nghĩa tiếng Việt
    private String wordType;         // Loại từ: Danh từ, Động từ, Tính từ, Phó từ, Cụm từ
    private Integer topikLevel;      // 1, 2, 3, 4, 5, 6
    private String topikLevelName;   // TOPIK I (Cấp 1), TOPIK II (Cấp 3)...
    private String topic;            // Chủ đề (Gia đình, Đời sống, v.v.)
    private String audioUrl;         // Đường dẫn âm thanh
    private String exampleKr;        // Ví dụ tiếng Hàn
    private String exampleVi;        // Dịch ví dụ
    private String status;           // ACTIVE / INACTIVE
    private String createdAt;        // Ngày tạo dd/MM/yyyy HH:mm
    private String updatedAt;        // Ngày sửa dd/MM/yyyy HH:mm

    public VocabularyDTO() { // constructor rỗng (JPA / Spring cần)
        this.status = "ACTIVE"; // mặc định ACTIVE
        LocalDateTime now = LocalDateTime.now(); // thời điểm hiện tại
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // định dạng dd/MM/yyyy HH:mm
        this.createdAt = now.format(dtf); // ngày tạo
        this.updatedAt = now.format(dtf); // ngày sửa
    }

    public VocabularyDTO(Long id, String word, String romanization, String meaning, String wordType, // constructor đầy đủ
                         Integer topikLevel, String topic, String audioUrl, String exampleKr, // cấp, chủ đề, audio, ví dụ Hàn
                         String exampleVi, String status, String createdAt, String updatedAt) { // ví dụ Việt, trạng thái, ngày tạo / sửa
        this.id = id; // gán id
        this.word = word; // gán word
        this.romanization = romanization; // gán romanization
        this.meaning = meaning; // gán meaning
        this.wordType = wordType; // gán wordType
        this.topikLevel = topikLevel; // gán topikLevel
        this.topikLevelName = formatTopikName(topikLevel); // tên cấp TOPIK → VocabularyDTO.formatTopikName() dòng 52
        this.topic = topic; // gán topic
        this.audioUrl = audioUrl; // gán audioUrl
        this.exampleKr = exampleKr; // gán exampleKr
        this.exampleVi = exampleVi; // gán exampleVi
        this.status = (status != null && !status.isEmpty()) ? status : "ACTIVE"; // trống -> ACTIVE
        this.createdAt = createdAt; // gán createdAt
        this.updatedAt = updatedAt; // gán updatedAt
    }

    // ===== CẤP -> TÊN HIỂN THỊ =====
    public static String formatTopikName(Integer level) { // level = 1..6
        if (level == null) return "Chưa phân cấp"; // chưa có cấp
        switch (level) { // theo cấp
            case 1: return "TOPIK I · Cấp 1"; // cấp 1
            case 2: return "TOPIK I · Cấp 2"; // cấp 2
            case 3: return "TOPIK II · Cấp 3"; // cấp 3
            case 4: return "TOPIK II · Cấp 4"; // cấp 4
            case 5: return "TOPIK II · Cấp 5"; // cấp 5
            case 6: return "TOPIK II · Cấp 6"; // cấp 6
            default: return "Cấp " + level; // khác
        }
    }

    // Getters and Setters
    public Long getId() { // getter id
        return id; // trả id
    }
    public void setId(Long id) { // setter id
        this.id = id; // gán id
    }
    public String getWord() { // getter word
        return word; // trả word
    }
    public void setWord(String word) { // setter word
        this.word = word; // gán word
    }
    public String getRomanization() { // getter romanization
        return romanization; // trả romanization
    }
    public void setRomanization(String romanization) { // setter romanization
        this.romanization = romanization; // gán romanization
    }
    public String getMeaning() { // getter meaning
        return meaning; // trả meaning
    }
    public void setMeaning(String meaning) { // setter meaning
        this.meaning = meaning; // gán meaning
    }
    public String getWordType() { // getter wordType
        return wordType; // trả wordType
    }
    public void setWordType(String wordType) { // setter wordType
        this.wordType = wordType; // gán wordType
    }
    public Integer getTopikLevel() { // getter topikLevel
        return topikLevel; // trả topikLevel
    }
    public void setTopikLevel(Integer topikLevel) { // setter topikLevel
        this.topikLevel = topikLevel; // gán topikLevel
        this.topikLevelName = formatTopikName(topikLevel); // cập nhật tên cấp khi đổi cấp → VocabularyDTO.formatTopikName() dòng 52
    }
    public String getTopikLevelName() { // getter topikLevelName
        return topikLevelName; // trả topikLevelName
    }
    public void setTopikLevelName(String topikLevelName) { // setter topikLevelName
        this.topikLevelName = topikLevelName; // gán topikLevelName
    }
    public String getTopic() { // getter topic
        return topic; // trả topic
    }
    public void setTopic(String topic) { // setter topic
        this.topic = topic; // gán topic
    }
    public String getAudioUrl() { // getter audioUrl
        return audioUrl; // trả audioUrl
    }
    public void setAudioUrl(String audioUrl) { // setter audioUrl
        this.audioUrl = audioUrl; // gán audioUrl
    }
    public String getExampleKr() { // getter exampleKr
        return exampleKr; // trả exampleKr
    }
    public void setExampleKr(String exampleKr) { // setter exampleKr
        this.exampleKr = exampleKr; // gán exampleKr
    }
    public String getExampleVi() { // getter exampleVi
        return exampleVi; // trả exampleVi
    }
    public void setExampleVi(String exampleVi) { // setter exampleVi
        this.exampleVi = exampleVi; // gán exampleVi
    }
    public String getStatus() { // getter status
        return status; // trả status
    }
    public void setStatus(String status) { // setter status
        this.status = status; // gán status
    }
    public String getCreatedAt() { // getter createdAt
        return createdAt; // trả createdAt
    }
    public void setCreatedAt(String createdAt) { // setter createdAt
        this.createdAt = createdAt; // gán createdAt
    }
    public String getUpdatedAt() { // getter updatedAt
        return updatedAt; // trả updatedAt
    }
    public void setUpdatedAt(String updatedAt) { // setter updatedAt
        this.updatedAt = updatedAt; // gán updatedAt
    }

    public boolean isActive() { // getter active
        return "ACTIVE".equalsIgnoreCase(this.status); // đang hiển thị
    }
}
