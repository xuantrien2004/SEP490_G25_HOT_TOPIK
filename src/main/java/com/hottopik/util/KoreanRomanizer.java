package com.hottopik.util; // gói tiện ích

// ===== KoreanRomanizer: PHIÊN ÂM TIẾNG HÀN SANG CHỮ LATINH =====
// Gọi từ VocabularyService, ContentVocabularyController (tự sinh phiên âm khi thêm từ)
public class KoreanRomanizer { // class tiện ích

    private static final String[] CHOSEONG = { // phụ âm đầu (19 ký tự)
            "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h" // phiên âm
    };

    private static final String[] JUNGSEONG = { // nguyên âm (21 ký tự)
            "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i" // phiên âm
    };

    private static final String[] JONGSEONG = { // phụ âm cuối (28 trường hợp, gồm không có)
            "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "p", "l", "t", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t" // phiên âm
    };

    // ===== PHIÊN ÂM 1 CHUỖI =====
    // [Luồng] Gọi từ: ContentVocabularyController.saveVocabulary() dòng 492, VocabularyService.addSampleInMemory() dòng 369, VocabularyService.saveOrUpdate() dòng 798, VocabularyService.bulkCreateEntities() dòng 1112, VocabularyService.importTopicsAndVocabularies() dòng 1479
    public static String romanize(String korean) { // korean = chữ Hàn
        if (korean == null || korean.isEmpty()) return ""; // trống -> ""
        StringBuilder sb = new StringBuilder(); // kết quả

        for (int i = 0; i < korean.length(); i++) { // duyệt từng ký tự
            char c = korean.charAt(i); // ký tự hiện tại

            if (c >= 0xAC00 && c <= 0xD7A3) { // là âm tiết Hangul (가..힣)
                int unicode = c - 0xAC00; // vị trí trong bảng Unicode
                int choseongIndex = unicode / (21 * 28); // chỉ số phụ âm đầu
                int jungseongIndex = (unicode % (21 * 28)) / 28; // chỉ số nguyên âm
                int jongseongIndex = unicode % 28; // chỉ số phụ âm cuối

                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ' && sb.charAt(sb.length() - 1) != '-') { // không phải đầu từ
                    sb.append("-"); // nối các âm tiết bằng "-"
                }

                sb.append(CHOSEONG[choseongIndex]); // ghép phụ âm đầu
                sb.append(JUNGSEONG[jungseongIndex]); // ghép nguyên âm
                sb.append(JONGSEONG[jongseongIndex]); // ghép phụ âm cuối
            } else { // ký tự khác
                sb.append(c); // giữ nguyên
            }
        }
        return sb.toString().trim(); // trả chuỗi phiên âm
    }
}
