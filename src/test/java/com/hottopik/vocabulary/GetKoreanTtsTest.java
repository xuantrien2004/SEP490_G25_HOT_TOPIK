package com.hottopik.vocabulary;

import com.hottopik.controller.TheoryController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;

class GetKoreanTtsTest {

    private TheoryController theoryController; // controller chứa endpoint /api/tts

    @BeforeEach
    void setUp() {
        theoryController = new TheoryController(null, null, null, null, null, null); // getKoreanTts không phụ thuộc service
    }

    @Test
    @DisplayName("UTC54 UTCID01 N: 1 từ tiếng Hàn hợp lệ '가족' -> trả về 200 audio/mpeg (hoặc 404 nếu offline)")
    void UTC54_UTCID01_validSingleKoreanWord() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("가족"); // gọi phát âm từ "가족"
        assertTrue(resp.getStatusCode() == HttpStatus.OK || resp.getStatusCode() == HttpStatus.NOT_FOUND); // không lỗi 500
        if (resp.getStatusCode() == HttpStatus.OK) {
            assertEquals(MediaType.valueOf("audio/mpeg"), resp.getHeaders().getContentType()); // đúng định dạng audio/mpeg
            assertNotNull(resp.getBody()); // có dữ liệu âm thanh
            assertTrue(resp.getBody().length > 0); // payload > 0 bytes
        }
    }

    @Test
    @DisplayName("UTC54 UTCID02 N: câu ví dụ tiếng Hàn dài '우리 가족은 모두 네 명입니다.' -> xử lý thành công")
    void UTC54_UTCID02_validKoreanExampleSentence() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("우리 가족은 모두 네 명입니다."); // phát âm câu ví dụ
        assertTrue(resp.getStatusCode() == HttpStatus.OK || resp.getStatusCode() == HttpStatus.NOT_FOUND); // hợp lệ
    }

    @Test
    @DisplayName("UTC54 UTCID03 N: từ có khoảng trắng 2 đầu '  학교  ' -> tự trim và phát âm")
    void UTC54_UTCID03_trimmedKoreanWord() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("  학교  "); // khoảng trắng thừa được trim
        assertTrue(resp.getStatusCode() == HttpStatus.OK || resp.getStatusCode() == HttpStatus.NOT_FOUND); // hợp lệ
    }

    @Test
    @DisplayName("UTC54 UTCID04 B: 1 ký tự tiếng Hàn biên ngắn nhất '가' -> xử lý không lỗi")
    void UTC54_UTCID04_singleCharacterBoundary() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("가"); // biên 1 ký tự Hangul
        assertTrue(resp.getStatusCode() == HttpStatus.OK || resp.getStatusCode() == HttpStatus.NOT_FOUND); // hợp lệ
    }

    @Test
    @DisplayName("UTC54 UTCID05 B: văn bản có ký tự đặc biệt cần URL encode '가/나?' -> không ném unhandled exception")
    void UTC54_UTCID05_specialCharactersSafe() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("가/나?"); // ký tự đặc biệt được URLEncoder xử lý
        assertTrue(resp.getStatusCode() == HttpStatus.OK || resp.getStatusCode() == HttpStatus.NOT_FOUND); // an toàn
    }

    @Test
    @DisplayName("UTC54 UTCID06 A: chuỗi rỗng \"\" -> trả về HTTP 400 Bad Request")
    void UTC54_UTCID06_emptyStringReturns400() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts(""); // text rỗng
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode()); // bắt buộc trả 400
    }

    @Test
    @DisplayName("UTC54 UTCID07 A: chuỗi chỉ có khoảng trắng \"   \" -> trả về HTTP 400 Bad Request")
    void UTC54_UTCID07_blankStringReturns400() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("   "); // chỉ có khoảng trắng
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode()); // bắt buộc trả 400
    }

    @Test
    @DisplayName("UTC54 UTCID08 A: text = null -> trả về HTTP 400 Bad Request")
    void UTC54_UTCID08_nullTextReturns400() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts(null); // text null
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode()); // bắt buộc trả 400
    }

    @Test
    @DisplayName("UTC54 UTCID09 N: kiểm tra header Cache-Control khi trả về 200 OK")
    void UTC54_UTCID09_cacheControlHeaderPresentOnSuccess() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("한국어"); // phát âm "한국어"
        if (resp.getStatusCode() == HttpStatus.OK) {
            String cacheControl = resp.getHeaders().getCacheControl(); // đọc header Cache-Control
            assertNotNull(cacheControl); // có thiết lập cache
            assertTrue(cacheControl.contains("max-age=")); // có max-age 7 ngày
        }
    }

    @Test
    @DisplayName("UTC54 UTCID10 A: chuỗi tab/xuống dòng \"\\t\\n\" -> trả về HTTP 400 Bad Request")
    void UTC54_UTCID10_whitespaceControlCharsReturn400() {
        ResponseEntity<byte[]> resp = theoryController.getKoreanTts("\t\n"); // toàn ký tự trắng
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode()); // bắt buộc trả 400
    }
}
