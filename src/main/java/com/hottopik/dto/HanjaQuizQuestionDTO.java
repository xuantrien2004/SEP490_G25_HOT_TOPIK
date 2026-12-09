package com.hottopik.dto; // gói com.hottopik.dto

import lombok.*; // các class trong gói lombok

import java.util.List; // kiểu List

// Represents one quiz question for the Hanja "Đoán nghĩa từ mới" mode.
// Contains the Korean word to guess, its Hanja, audio URL, and 4 choices (1 correct + 3 decoys).
// ===== HanjaQuizQuestionDTO: 1 CÂU QUIZ HÁN TỰ =====
// Tạo ở HanjaServiceImpl; hiển thị ở LearnerHanjaController
@Data // Lombok tạo getter / setter / toString / equals
@NoArgsConstructor // Lombok tạo constructor rỗng (JPA / Spring cần)
@AllArgsConstructor // Lombok tạo constructor đủ tham số
@Builder // Lombok tạo builder (X.builder()...build())
public class HanjaQuizQuestionDTO { // class DTO

    private Long vocabularyId; // id từ vựng của câu hỏi

    // Korean word shown to the learner (e.g. 학교)
    private String word; // từ tiếng Hàn

    // Hanja characters (e.g. 學校)
    private String hanjaWord; // từ Hán tự

    // Sino-Vietnamese reading (e.g. học hiệu)
    private String sinoVi; // tiếng Việt Hán Việt

    // Correct Vietnamese meaning
    private String correctMeaning; // nghĩa đúng

    // Audio URL for pronunciation
    private String audioUrl; // đường dẫn audio

    // Which root this word belongs to
    private String rootChar; // ký tự gốc
    private String rootSinoVi; // tiếng Việt Hán Việt gốc

    // 4 choices: one is correct, three are decoys.
    // The correct answer index is stored in correctChoiceIndex.
    private List<String> choices; // lựa chọn

    // 0-based index of the correct choice in the choices list
    private int correctChoiceIndex; // chỉ số phương án đúng
}
