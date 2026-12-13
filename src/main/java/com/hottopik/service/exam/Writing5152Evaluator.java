package com.hottopik.service.exam; // Gói service/exam

import java.util.*; // List, ArrayList...
import java.util.regex.Matcher; // Kết quả khớp regex
import java.util.regex.Pattern; // Biểu thức chính quy

// Lớp Writing5152Evaluator: đánh giá và chấm điểm tự động câu 51 và câu 52 theo chuẩn tiêu chí TOPIK II (không dùng AI, chạy bằng luật):
// 1. Nội dung và hoàn thành nhiệm vụ (Content & task execution) — 2.5 điểm / ý:
//    - Câu 51: Phù hợp mục đích giao tiếp (thư từ, thông báo, nhờ vả, xin lỗi, cảm ơn, hỏi đáp, mời hẹn...)
//    - Câu 52: Logic, định nghĩa, đối lập hoặc nhân quả dựa trên gợi ý trong bài.
//    - Trừ điểm: Hiểu đúng mạch văn nhưng từ vựng lệch ngữ cảnh trừ 1.0 - 1.5đ.
// 2. Sử dụng ngôn ngữ (Use of language) — 2.5 điểm / ý:
//    - Câu 51: Bắt buộc dùng đuôi kính ngữ trang trọng (-습니다/습니까?, -아/어/여야 합니다, -십시오, -바랍니다).
//      Nếu dùng đuôi văn viết (-ㄴ/는다, -다) hoặc đuôi thân mật (-아요/어요): trừ nặng đuôi câu (trừ 1.5đ).
//    - Câu 52: Bắt buộc dùng đuôi văn viết kết thúc bằng -ㄴ/는다, -다. Tuyệt đối KHÔNG dùng kính ngữ ở câu 52.
//      Nếu dùng kính ngữ (-습니다, -습니까, -아요/어요, -십시오): trừ nặng đuôi câu (trừ 1.5đ).
//    - Độ chính xác: Lỗi chính tả nhỏ hoặc chia sai trợ từ (이/가, 을/를) trừ 0.5 - 1.0đ.
// Tổng: Mỗi câu tối đa 10 điểm (Ý ㉠ 5đ, Ý ㉡ 5đ). Gọi từ AiGradingService (chấm câu 51/52).
public final class Writing5152Evaluator { // Lớp tiện ích tĩnh

    public record PartScore(double contentScore, double languageScore, String feedback) { // Record PartScore: điểm 1 ý (nội dung, ngôn ngữ, nhận xét)
        // Tổng điểm ý = nội dung + ngôn ngữ, làm tròn 1 chữ số, tối đa 5
        public double totalScore() {
            return Math.min(5.0, Math.round((contentScore + languageScore) * 10.0) / 10.0); // Tính
        }
    }

    public record EvaluationResult(double totalScore, PartScore part1, PartScore part2, String summary) {} // Record EvaluationResult: tổng điểm, điểm ý ㉠, điểm ý ㉡, tóm tắt

    private static final Pattern PATTERN_SUB_MARKERS = Pattern.compile( // Regex tách 2 ý theo ký hiệu ㉠/(ㄱ)/[ㄱ]/ㄱ./1. và ㉡/(ㄴ)/[ㄴ]/ㄴ./2.
            "(?s)(?:㉠|\\(ㄱ\\)|\\[ㄱ\\]|ㄱ\\.|1\\.)\\s*(.*?)(?:㉡|\\(ㄴ\\)|\\[ㄴ\\]|ㄴ\\.|2\\.)\\s*(.*)"
    );

    // [Luồng] Constructor private: Writing5152Evaluator là lớp tiện ích chỉ có hàm static (gọi thẳng Writing5152Evaluator.tênHàm(...)), không tạo đối tượng
    private Writing5152Evaluator() { // Không cho tạo đối tượng
    }

    // ===== CHẤM 1 CÂU 51/52 =====
    // questionNo: 51 hoặc 52; studentAnswer: bài làm; keys1/keys2: đáp án chấp nhận cho ㉠/㉡ (phân cách / hoặc |); modelAnswer: bài mẫu dự phòng
    // [Luồng] Gọi từ: ExamScoreCalculator.calculate() dòng 158, ExamScoreCalculator.calculateHistory() dòng 381
    public static EvaluationResult evaluate(int questionNo, String studentAnswer, String keys1, String keys2, String modelAnswer) {
        if (studentAnswer == null || studentAnswer.isBlank()) { // Bài trống
            return new EvaluationResult(0.0, // Trả 0 điểm
                    new PartScore(0.0, 0.0, "Ý ㉠: Chưa làm"),
                    new PartScore(0.0, 0.0, "Ý ㉡: Chưa làm"), // tạo mới PartScore
                    "Chưa làm bài"); // tiếp chuỗi của dòng trên
        }

        String[] subParts = splitSubParts(studentAnswer); // Tách bài làm thành 2 ý → Writing5152Evaluator.splitSubParts() dòng 67
        String ans1 = subParts[0]; // Ý ㉠
        String ans2 = subParts[1]; // Ý ㉡

        List<String> options1 = extractOptions(keys1, modelAnswer, "㉠"); // Danh sách đáp án chấp nhận ㉠ → Writing5152Evaluator.extractOptions() dòng 125
        List<String> options2 = extractOptions(keys2, modelAnswer, "㉡"); // Danh sách đáp án chấp nhận ㉡ → Writing5152Evaluator.extractOptions() dòng 125

        PartScore p1 = evaluatePart(questionNo, ans1, options1, "Ý ㉠"); // Chấm ý ㉠ → Writing5152Evaluator.evaluatePart() dòng 152
        PartScore p2 = evaluatePart(questionNo, ans2, options2, "Ý ㉡"); // Chấm ý ㉡ → Writing5152Evaluator.evaluatePart() dòng 152

        double total = Math.min(10.0, Math.round((p1.totalScore() + p2.totalScore()) * 10.0) / 10.0); // Tổng 2 ý, tối đa 10 → Writing5152Evaluator.PartScore.totalScore() dòng 23
        String summary = "Ý ㉠: " + p1.totalScore() + "/5đ · Ý ㉡: " + p2.totalScore() + "/5đ"; // Dòng tóm tắt → Writing5152Evaluator.PartScore.totalScore() dòng 23

        return new EvaluationResult(total, p1, p2, summary); // Trả kết quả
    }

    // ===== TÁCH BÀI LÀM THÀNH 2 Ý ㉠, ㉡ =====
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluate() dòng 49
    public static String[] splitSubParts(String text) {
        if (text == null || text.isBlank()) { // Trống
            return new String[]{"", ""}; // 2 chuỗi rỗng
        }
        String trimmed = text.trim(); // Cắt khoảng trắng

        // 1. Dạng ký hiệu ㉠ và ㉡
        int idx1 = trimmed.indexOf('㉠'); // Vị trí ㉠
        int idx2 = trimmed.indexOf('㉡'); // Vị trí ㉡
        if (idx1 != -1 && idx2 != -1 && idx2 > idx1) { // Có đủ và đúng thứ tự
            return new String[]{ // Phần giữa ㉠ và ㉡, phần sau ㉡
                    cleanPrefix(trimmed.substring(idx1 + 1, idx2)), // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
                    cleanPrefix(trimmed.substring(idx2 + 1)) // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
            };
        }

        // 2. Dạng (ㄱ) và (ㄴ), [ㄱ] và [ㄴ], 1. và 2., ㄱ. và ㄴ.
        Matcher m = PATTERN_SUB_MARKERS.matcher(trimmed); // Thử regex các ký hiệu khác
        if (m.find()) { // Khớp
            return new String[]{ // Lấy 2 nhóm
                    cleanPrefix(m.group(1)), // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
                    cleanPrefix(m.group(2)) // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
            };
        }

        // 3. Dạng xuống dòng
        String[] lines = trimmed.split("\\r?\\n"); // Tách theo dòng
        if (lines.length >= 2 && !lines[0].isBlank() && !lines[1].isBlank()) { // Có ít nhất 2 dòng không rỗng
            return new String[]{ // 2 dòng đầu
                    cleanPrefix(lines[0]), // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
                    cleanPrefix(lines[1]) // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
            };
        }

        // 4. Dạng phân tách bởi dấu phẩy hoặc chấm phẩy nếu có 2 vế rõ ràng
        if (trimmed.contains(",") || trimmed.contains(";")) { // Có dấu phẩy/chấm phẩy
            String[] parts = trimmed.split("[,;]", 2); // Tách làm 2 phần
            if (!parts[0].isBlank() && !parts[1].isBlank()) { // Cả 2 phần có nội dung
                return new String[]{ // trả new String[]{
                        cleanPrefix(parts[0]), // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
                        cleanPrefix(parts[1]) // constructor cleanPrefix → Writing5152Evaluator.cleanPrefix() dòng 118
                };
            }
        }

        // 5. Mặc định: đưa vào vế 1
        return new String[]{cleanPrefix(trimmed), ""}; // Không tách được: cả bài là ý ㉠ → Writing5152Evaluator.cleanPrefix() dòng 118
    }

    // Hàm phụ: bỏ ký hiệu đầu dòng (㉠㉡ㄱㄴ12()[].-:) rồi cắt khoảng trắng
    // [Luồng] Gọi từ: Writing5152Evaluator.splitSubParts() dòng 78, 79, 87 …, Writing5152Evaluator.extractOptions() dòng 129, 140, 144
    private static String cleanPrefix(String s) {
        if (s == null) return ""; // Null
        return s.replaceAll("^[㉠㉡ㄱㄴ12\\(\\)\\[\\]\\.\\-:\\s]+", "").trim(); // Xóa tiền tố
    }

    // Hàm phụ: lấy danh sách đáp án chấp nhận cho 1 ý; ưu tiên keys, không có thì tách từ bài mẫu theo nhãn ㉠/㉡
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluate() dòng 53, 54
    private static List<String> extractOptions(String keys, String modelAnswer, String label) {
        List<String> list = new ArrayList<>(); // Kết quả
        if (keys != null && !keys.isBlank()) { // Có keys
            for (String part : keys.split("[/|]")) { // Tách theo / hoặc |
                String clean = cleanPrefix(part.trim()); // Làm sạch → Writing5152Evaluator.cleanPrefix() dòng 118
                if (!clean.isBlank()) list.add(clean); // Thêm
            }
        }
        if (list.isEmpty() && modelAnswer != null && !modelAnswer.isBlank()) { // Không có keys mà có bài mẫu
            if (modelAnswer.contains(label)) { // Bài mẫu có nhãn
                int start = modelAnswer.indexOf(label) + label.length(); // Vị trí sau nhãn
                String otherLabel = label.equals("㉠") ? "㉡" : "㉠"; // Nhãn còn lại
                int end = modelAnswer.indexOf(otherLabel, start); // Vị trí nhãn còn lại
                String sub = end != -1 ? modelAnswer.substring(start, end) : modelAnswer.substring(start); // Phần của nhãn này
                for (String part : sub.split("[/|]")) { // Tách các đáp án
                    String clean = cleanPrefix(part.trim()); // Làm sạch → Writing5152Evaluator.cleanPrefix() dòng 118
                    if (!clean.isBlank()) list.add(clean); // Thêm
                }
            } else { // Không có nhãn
                list.add(cleanPrefix(modelAnswer.trim())); // Cả bài mẫu là 1 đáp án → Writing5152Evaluator.cleanPrefix() dòng 118
            }
        }
        return list; // Trả danh sách
    }

    // Hàm phụ: chấm 1 ý (tối đa 5đ = nội dung 2.5 + ngôn ngữ 2.5)
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluate() dòng 56, 57
    private static PartScore evaluatePart(int questionNo, String studentPart, List<String> targetOptions, String partLabel) {
        if (studentPart == null || studentPart.isBlank()) { // Ý trống
            return new PartScore(0.0, 0.0, partLabel + ": Chưa làm (0đ)"); // 0 điểm
        }

        String cleaned = studentPart.trim().replaceAll("[\\.?,!]+$", "").trim(); // Bỏ dấu câu cuối
        if (cleaned.isBlank()) { // Chỉ còn dấu câu
            return new PartScore(0.0, 0.0, partLabel + ": Chưa làm (0đ)"); // trả new PartScore(0.0, 0.0, partLabel + ": Chưa làm (…
        }

        // 1. Đánh giá Sử dụng ngôn ngữ (Language - 2.5đ)
        // a. Đuôi câu (1.5đ)
        double verbEndingScore = 1.5; // Điểm đuôi câu (tối đa 1.5)
        String langNote = null; // Ghi chú về ngôn ngữ

        if (questionNo == 51) { // Câu 51: cần đuôi kính ngữ trang trọng
            // Câu 51: Bắt buộc dùng đuôi kính ngữ trang trọng (-습니다/습니까?, -ㅂ니다/ㅂ니까, -아/어/여야 합니다, -십시오, -바랍니다)
            boolean isFormalEnding = endsWithAny(cleaned, // Có đuôi trang trọng? → Writing5152Evaluator.endsWithAny() dòng 247
                    "니다", "니까", "십시오", "으십시오", "바랍니다", "시기 바랍니다", "으시기 바랍니다",
                    "드립니다", "드리겠습니다", "고자 합니다", "려고 합니다", "려 합니다", "야 합니다", "해야 합니다", // tiếp chuỗi của dòng trên
                    "되어야 합니다", "하여야 합니다", "부탁드립니다", "감사합니다", "죄송합니다"); // tiếp chuỗi của dòng trên

            boolean isInformalPolite = endsWithAny(cleaned, "요", "죠", "네요"); // Đuôi thân mật? → Writing5152Evaluator.endsWithAny() dòng 247
            boolean isPlainWritten = endsWithAny(cleaned, "ㄴ다", "는다", "다") && !isFormalEnding; // Đuôi văn viết? → Writing5152Evaluator.endsWithAny() dòng 247

            if (isInformalPolite) { // Thân mật -> 0
                verbEndingScore = 0.0; // cập nhật verbEndingScore
                langNote = "Dùng đuôi thân mật (-아요/어요) thay vì đuôi trang trọng (-습니다/습니까)"; // cập nhật langNote
            } else if (isPlainWritten) { // Văn viết -> 0
                verbEndingScore = 0.0; // cập nhật verbEndingScore
                langNote = "Dùng đuôi văn viết (-ㄴ/는다) thay vì đuôi kính ngữ trang trọng (-습니다/습니까)"; // cập nhật langNote
            } else if (isFormalEnding) { // Trang trọng -> đủ 1.5
                verbEndingScore = 1.5; // cập nhật verbEndingScore
            } else { // Khác -> 0.5
                verbEndingScore = 0.5; // cập nhật verbEndingScore
                langNote = "Đuôi câu chưa chuẩn thể kính ngữ trang trọng"; // cập nhật langNote
            }
        } else if (questionNo == 52) { // Câu 52: cần đuôi văn viết
            // Câu 52: Bắt buộc dùng đuôi văn viết (-ㄴ/는다, -다). Tuyệt đối không dùng kính ngữ.
            boolean hasHonorific = endsWithAny(cleaned, "니다", "니까", "요", "죠", "십시오", "으십시오", "드립니다", "바랍니다"); // Có kính ngữ? → Writing5152Evaluator.endsWithAny() dòng 247
            boolean isPlainWritten = endsWithAny(cleaned, "ㄴ다", "는다", "다"); // Có đuôi văn viết? → Writing5152Evaluator.endsWithAny() dòng 247

            if (hasHonorific) { // Kính ngữ -> 0
                verbEndingScore = 0.0; // cập nhật verbEndingScore
                langNote = "Tuyệt đối không dùng đuôi kính ngữ ở câu 52, bắt buộc dùng đuôi văn viết (-ㄴ/는다, -다)"; // cập nhật langNote
            } else if (isPlainWritten) { // Văn viết -> 1.5
                verbEndingScore = 1.5; // cập nhật verbEndingScore
            } else { // Khác -> 0.5
                verbEndingScore = 0.5; // cập nhật verbEndingScore
                langNote = "Đuôi câu chưa đúng thể văn viết (-ㄴ/는다, -다)"; // cập nhật langNote
            }
        }

        // b. Độ chính xác từ vựng, chính tả, trợ từ (1.0đ)
        double bestSimilarity = calculateBestSimilarity(cleaned, targetOptions); // Độ giống cao nhất với đáp án (cả câu) → Writing5152Evaluator.calculateBestSimilarity() dòng 258
        double stemSimilarity = calculateBestStemSimilarity(cleaned, targetOptions); // Độ giống cao nhất sau khi bỏ đuôi → Writing5152Evaluator.calculateBestStemSimilarity() dòng 272
        double effectiveSimilarity = Math.max(bestSimilarity, stemSimilarity); // Lấy giá trị lớn hơn
        double accuracyScore; // Điểm chính xác (tối đa 1.0)
        if (effectiveSimilarity >= 0.70) { // >= 70% giống
            accuracyScore = 1.0; // cập nhật accuracyScore
        } else if (effectiveSimilarity >= 0.40) { // 40-70%
            accuracyScore = 0.5; // trừ 0.5đ lỗi nhỏ
        } else { // < 40%
            accuracyScore = 0.0; // cập nhật accuracyScore
        }

        double languageScore = Math.min(2.5, verbEndingScore + accuracyScore); // Điểm ngôn ngữ = đuôi + chính xác, tối đa 2.5

        // 2. Đánh giá Nội dung & Hoàn thành nhiệm vụ (Content - 2.5đ)
        double contentScore; // Điểm nội dung
        if (effectiveSimilarity >= 0.70) { // Giống >= 70% -> đủ điểm
            contentScore = 2.5; // cập nhật contentScore
        } else { // Chưa đủ giống
            // Kiểm tra mức độ bao phủ từ khóa chính (semantic stem overlap)
            double keywordMatch = calculateKeywordMatch(cleaned, targetOptions); // Tỉ lệ từ khóa trùng → Writing5152Evaluator.calculateKeywordMatch() dòng 328
            if (keywordMatch >= 0.70) { // >= 70%
                contentScore = 2.5; // cập nhật contentScore
            } else if (keywordMatch >= 0.35) { // 35-70%
                contentScore = 1.5; // hiểu đúng mạch văn nhưng từ vựng hơi lệch ngữ cảnh một chút (trừ 1đ)
            } else if (keywordMatch > 0.15) { // 15-35%
                contentScore = 1.0; // cập nhật contentScore
            } else { // <= 15%
                contentScore = 0.0; // lạc đề
            }
        }

        double partTotal = Math.min(5.0, Math.round((contentScore + languageScore) * 10.0) / 10.0); // Tổng ý, tối đa 5
        String feedback = partLabel + ": " + partTotal + "/5đ (Nội dung: " + contentScore + "/2.5đ, Ngôn ngữ: " + languageScore + "/2.5đ" // Nhận xét chi tiết
                + (langNote != null ? " · " + langNote : "") + ")";

        return new PartScore(contentScore, languageScore, feedback); // Trả điểm ý
    }

    // Hàm phụ: câu (bỏ dấu câu cuối) có kết thúc bằng 1 trong các hậu tố không
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluatePart() dòng 169, 174, 175 …
    private static boolean endsWithAny(String text, String... suffixes) {
        if (text == null) return false; // Null
        String s = text.trim().replaceAll("[\\.?,!]+$", "").trim(); // Bỏ dấu câu cuối
        for (String suffix : suffixes) { // Duyệt hậu tố
            if (s.endsWith(suffix)) return true; // Khớp
        }
        return false; // Không khớp
    }

    // Hàm phụ: độ giống lớn nhất giữa bài làm và các đáp án (không có đáp án: > 2 ký tự cho 0.6)
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluatePart() dòng 206
    private static double calculateBestSimilarity(String student, List<String> targetOptions) {
        if (targetOptions == null || targetOptions.isEmpty()) { // Không có đáp án
            return student.length() > 2 ? 0.6 : 0.0; // trả kết quả của student.length()
        }
        double best = 0.0; // Giá trị lớn nhất
        for (String opt : targetOptions) { // Duyệt đáp án
            double sim = stringSimilarity(student, opt); // Độ giống → Writing5152Evaluator.stringSimilarity() dòng 293
            if (sim > best) best = sim; // Cập nhật
        }
        return best; // Trả kết quả
    }

    // Hàm phụ: độ giống sau khi bỏ đuôi câu (so phần gốc)
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluatePart() dòng 207
    private static double calculateBestStemSimilarity(String student, List<String> targetOptions) {
        if (targetOptions == null || targetOptions.isEmpty()) return 0.5; // Không có đáp án
        String sStem = stripEnding(student); // Gốc của bài làm → Writing5152Evaluator.stripEnding() dòng 286
        double best = 0.0; // Giá trị lớn nhất
        for (String opt : targetOptions) { // Duyệt
            String oStem = stripEnding(opt); // Gốc của đáp án → Writing5152Evaluator.stripEnding() dòng 286
            double sim = stringSimilarity(sStem, oStem); // Độ giống → Writing5152Evaluator.stringSimilarity() dòng 293
            if (sim > best) best = sim; // Cập nhật
        }
        return best; // Trả kết quả
    }

    // Hàm phụ: bỏ các đuôi câu tiếng Hàn phổ biến
    // [Luồng] Gọi từ: Writing5152Evaluator.calculateBestStemSimilarity() dòng 274, 277
    private static String stripEnding(String s) {
        if (s == null) return ""; // Null
        return s.trim().replaceAll("([습납합칩됩립]니다|[습납합칩됩립]니까|습니다|습니까|니다|니까|십시오|으십시오|바랍니다|드립니다|싶습니다|싶어요|주십시오|주세요|합니다|해요|ㄴ다|는다|[난친된린]다|다)$", "").trim(); // Xóa đuôi bằng regex
    }

    // Hàm phụ: độ giống 2 chuỗi (0..1): bằng nhau 1, chứa nhau theo tỉ lệ độ dài, còn lại theo khoảng cách Levenshtein
    // [Luồng] Gọi từ: Writing5152Evaluator.calculateBestSimilarity() dòng 264, Writing5152Evaluator.calculateBestStemSimilarity() dòng 278
    private static double stringSimilarity(String s1, String s2) {
        String c1 = s1.replaceAll("\\s+", ""); // Bỏ khoảng trắng
        String c2 = s2.replaceAll("\\s+", ""); // Bỏ khoảng trắng
        if (c1.equals(c2)) return 1.0; // Bằng nhau
        if (c1.contains(c2) || c2.contains(c1)) { // Chuỗi này chứa chuỗi kia
            int minLen = Math.min(c1.length(), c2.length()); // Độ dài ngắn
            int maxLen = Math.max(c1.length(), c2.length()); // Độ dài dài
            return (double) minLen / maxLen; // Tỉ lệ
        }
        int dist = levenshteinDistance(c1, c2); // Khoảng cách chỉnh sửa → Writing5152Evaluator.levenshteinDistance() dòng 310
        int maxLen = Math.max(c1.length(), c2.length()); // Độ dài lớn
        if (maxLen == 0) return 1.0; // Cả 2 rỗng
        return Math.max(0.0, 1.0 - ((double) dist / maxLen)); // 1 - khoảng cách / độ dài
    }

    // Hàm phụ: khoảng cách Levenshtein (số thao tác thêm/xóa/sửa ký tự) bằng quy hoạch động 1 mảng
    // [Luồng] Gọi từ: Writing5152Evaluator.stringSimilarity() dòng 302
    private static int levenshteinDistance(String s1, String s2) {
        int[] costs = new int[s2.length() + 1]; // Mảng chi phí
        for (int j = 0; j <= s2.length(); j++) costs[j] = j; // Khởi tạo hàng đầu
        for (int i = 1; i <= s1.length(); i++) { // Duyệt ký tự chuỗi 1
            costs[0] = i; // Cột đầu
            int nw = i - 1; // Giá trị chéo
            for (int j = 1; j <= s2.length(); j++) { // Duyệt ký tự chuỗi 2
                int cj = Math.min(1 + Math.min(costs[j], costs[j - 1]), // Chi phí nhỏ nhất của thêm/xóa/sửa
                        s1.charAt(i - 1) == s2.charAt(j - 1) ? nw : nw + 1);
                nw = costs[j]; // Lưu giá trị chéo
                costs[j] = cj; // Cập nhật
            }
        }
        return costs[s2.length()]; // Kết quả
    }

    // Hàm phụ: tỉ lệ từ khóa của đáp án xuất hiện trong bài làm (lấy cao nhất)
    // [Luồng] Gọi từ: Writing5152Evaluator.evaluatePart() dòng 226
    private static double calculateKeywordMatch(String student, List<String> targetOptions) {
        if (targetOptions == null || targetOptions.isEmpty()) return 0.5; // Không có đáp án
        double bestMatch = 0.0; // Giá trị lớn nhất
        for (String opt : targetOptions) { // Duyệt đáp án
            List<String> keywords = extractKeywords(opt); // Từ khóa của đáp án → Writing5152Evaluator.extractKeywords() dòng 346
            if (keywords.isEmpty()) continue; // Không có từ khóa
            int hit = 0; // Số từ khóa trúng
            for (String kw : keywords) { // Duyệt
                if (student.contains(kw)) hit++; // Có trong bài làm
            }
            double ratio = (double) hit / keywords.size(); // Tỉ lệ
            if (ratio > bestMatch) bestMatch = ratio; // Cập nhật
        }
        return bestMatch; // Trả kết quả
    }

    // Hàm phụ: tách từ khóa của đáp án (bỏ ký hiệu, đuôi câu, trợ từ; giữ từ >= 2 ký tự)
    // [Luồng] Gọi từ: Writing5152Evaluator.calculateKeywordMatch() dòng 332
    private static List<String> extractKeywords(String target) {
        String cleaned = target.replaceAll("[㉠㉡\\(ㄱ\\)\\(ㄴ\\)\\[ㄱ\\]\\[ㄴ\\]\\.?,!]", " ") // Bỏ ký hiệu và dấu câu
                .replaceAll("습니다|습니까|십시오|으십시오|바랍니다|드립니다|려고합니다|고자합니다|야합니다|해야합니다|ㄴ다|는다", " ") // Bỏ đuôi câu
                .replaceAll("을|를|이|가|에|에서|은|는|도|로|으로", " "); // Bỏ trợ từ
        String[] tokens = cleaned.split("\\s+"); // Tách theo khoảng trắng
        List<String> list = new ArrayList<>(); // Kết quả
        for (String t : tokens) { // Duyệt
            String tr = t.trim(); // Cắt khoảng trắng
            if (tr.length() >= 2) list.add(tr); // Giữ từ >= 2 ký tự
        }
        return list; // Trả danh sách
    }
}
