package com.hottopik.service; // Gói service: lớp nghiệp vụ

import com.hottopik.dto.HanjaImportPreviewDTO; // DTO kết quả xem trước import Excel Hán tự
import com.hottopik.dto.HanjaImportResultDTO; // DTO kết quả import Excel Hán tự
import com.hottopik.dto.HanjaQuizQuestionDTO; // DTO 1 câu hỏi quiz Hán tự
import com.hottopik.dto.HanjaRootDTO; // DTO chữ Hán gốc (kèm danh sách từ liên quan)
import com.hottopik.dto.HanjaWordDTO; // DTO từ Hán Việt liên quan
import java.time.format.DateTimeFormatter; // Định dạng ngày giờ
import com.hottopik.entity.HanjaRoot; // Entity chữ Hán gốc (bảng hanja_roots)
import com.hottopik.entity.HanjaRootWord; // Entity bảng nối chữ Hán gốc - từ vựng (hanja_root_words)
import com.hottopik.entity.HanjaRootWordId; // Khóa chính kép của bảng nối (rootId, vocabId)
import com.hottopik.entity.Vocabulary; // Entity từ vựng (từ liên quan được lưu ở bảng từ vựng)
import com.hottopik.repository.HanjaRootRepository; // Repository chữ Hán gốc
import com.hottopik.repository.HanjaRootWordRepository; // Repository bảng nối
import com.hottopik.repository.VocabularyRepository; // Repository từ vựng
import jakarta.annotation.PostConstruct; // Chạy hàm init() ngay sau khi bean được tạo
import org.apache.poi.ss.usermodel.*; // Apache POI: đọc/ghi Excel
import org.apache.poi.xssf.usermodel.XSSFWorkbook; // Apache POI: tạo file .xlsx
import org.springframework.beans.factory.annotation.Autowired; // Tiêm phụ thuộc
import org.springframework.stereotype.Service; // Đánh dấu Spring Bean tầng service
import org.springframework.transaction.annotation.Transactional; // Quản lý transaction
import org.springframework.web.multipart.MultipartFile; // File upload

import java.io.ByteArrayOutputStream; // Bộ đệm ghi file ra byte
import java.io.InputStream; // Luồng đọc file upload
import java.time.LocalDateTime; // Thời điểm hiện tại
import java.util.*; // List, Map, Set, Random...

// Lớp HanjaServiceImpl: cài đặt interface HanjaService cho module Hán tự (Hán Việt).
// - Content Manager: CRUD chữ Hán gốc + từ liên quan, bật/tắt trạng thái, tải mẫu / xem trước / import Excel.
// - Học viên: danh sách chữ Hán ACTIVE, quiz Hán tự.
// Được gọi từ ContentHanjaController, ContentPortalController (Content Manager), LearnerHanjaController, TheoryController (học viên).
@Service // Spring tạo 1 bean
public class HanjaServiceImpl implements HanjaService { // Cài đặt interface HanjaService (controller tiêm qua interface)

    private final HanjaRootRepository hanjaRootRepository; // Truy vấn bảng chữ Hán gốc
    private final HanjaRootWordRepository hanjaRootWordRepository; // Truy vấn bảng nối chữ Hán - từ vựng
    private final VocabularyRepository vocabularyRepository; // Truy vấn/lưu từ vựng (từ liên quan)

    // [Luồng] Constructor: Spring tự tạo bean HanjaServiceImpl và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired // Spring tiêm qua constructor này
    public HanjaServiceImpl(HanjaRootRepository hanjaRootRepository,
                            HanjaRootWordRepository hanjaRootWordRepository, // hanjaRootWordRepository = repo Hán tự gốc từ
                            VocabularyRepository vocabularyRepository) { // vocabularyRepository = repo từ vựng
        this.hanjaRootRepository = hanjaRootRepository; // Gán repository chữ Hán
        this.hanjaRootWordRepository = hanjaRootWordRepository; // Gán repository bảng nối
        this.vocabularyRepository = vocabularyRepository; // Gán repository từ vựng
    }

    // ===== KHỞI TẠO DỮ LIỆU MẪU =====
    // Chạy 1 lần khi ứng dụng khởi động: nếu bảng chữ Hán trống thì nạp dữ liệu mẫu.
    @PostConstruct // Spring gọi sau khi tiêm xong phụ thuộc
    public void init() {
        try { // bắt lỗi cho khối lệnh bên dưới
            seedInitialHanjaRootsIfEmpty(); // Hàm phụ seedInitialHanjaRootsIfEmpty() (cuối file) → HanjaServiceImpl.seedInitialHanjaRootsIfEmpty() dòng 957
        } catch (Exception e) { // Lỗi seed không làm sập ứng dụng
            System.err.println("Notice: Hanja seed check: " + e.getMessage()); // Chỉ in cảnh báo ra console
        }
    }

    // ===== DANH SÁCH CHỮ HÁN (có tìm kiếm / lọc trạng thái) =====
    // Gọi từ ContentHanjaController / LearnerHanjaController; query = từ khóa, status = ACTIVE/DRAFT/null.
    @Override // Cài đặt method của interface
    @Transactional(readOnly = true) // Chỉ đọc
    public List<HanjaRootDTO> getAllHanjaRoots(String query, String status) {
        List<HanjaRoot> roots = hanjaRootRepository.searchRoots(query, status); // Gọi HanjaRootRepository.searchRoots() dòng 36: truy vấn tìm theo từ khóa và trạng thái
        List<HanjaRootDTO> result = new ArrayList<>(); // Danh sách DTO trả về
        for (HanjaRoot root : roots) { // Duyệt từng chữ Hán
            result.add(convertToDTO(root)); // Hàm phụ convertToDTO(): entity -> DTO kèm từ liên quan → HanjaServiceImpl.convertToDTO() dòng 390
        }
        return result; // Trả về controller
    }

    // ===== LẤY 1 CHỮ HÁN THEO ID =====
    // [Luồng] Gọi từ: ContentHanjaController.getRootDetail() dòng 153, ContentHanjaController.deleteRoot() dòng 263, ContentHanjaController.viewHanjaWords() dòng 304, LearnerHanjaController.getRootDetail() dòng 67
    @Override
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public HanjaRootDTO getHanjaRootById(Integer id) { // hàm getHanjaRootById: lấy Hán tự gốc theo id (trả HanjaRootDTO)
        return hanjaRootRepository.findById(id) // Tìm theo id
                .map(this::convertToDTO) // Có -> chuyển DTO → HanjaServiceImpl.convertToDTO() dòng 390
                .orElse(null); // Không có -> null
    }

    // ===== TẠO CHỮ HÁN GỐC MỚI =====
    // Gọi từ ContentHanjaController (form thêm mới). Bắt buộc Chữ Hán, Tiếng Hàn, Âm Hán Việt; không trùng chữ Hán.
    @Override
    @Transactional // chạy trong giao dịch DB
    public HanjaRootDTO createHanjaRoot(HanjaRootDTO dto) { // hàm createHanjaRoot: tạo Hán tự gốc (trả HanjaRootDTO)
        if (dto.getHanjaChar() == null || dto.getHanjaChar().trim().isEmpty()) { // Thiếu chữ Hán
            throw new IllegalArgumentException("Vui lòng nhập Chữ Hán!"); // báo lỗi: Vui lòng nhập Chữ Hán!
        }
        if (dto.getKoReading() == null || dto.getKoReading().trim().isEmpty()) { // Thiếu cách đọc tiếng Hàn
            throw new IllegalArgumentException("Vui lòng nhập Tiếng Hàn!"); // báo lỗi: Vui lòng nhập Tiếng Hàn!
        }
        if (dto.getSinoVi() == null || dto.getSinoVi().trim().isEmpty()) { // Thiếu âm Hán Việt
            throw new IllegalArgumentException("Vui lòng nhập Âm Hán Việt!"); // báo lỗi: Vui lòng nhập Âm Hán Việt!
        }
        String cleanChar = dto.getHanjaChar().trim(); // Chữ Hán đã cắt khoảng trắng
        if (hanjaRootRepository.existsByHanjaChar(cleanChar)) { // Gọi HanjaRootRepository.existsByHanjaChar() dòng 21: kiểm tra trùng
            throw new IllegalArgumentException("Chữ Hán '" + cleanChar + "' đã tồn tại trong hệ thống!"); // Trùng -> báo lỗi (controller hiển thị flash message)
        }

        // Mặc định trạng thái luôn là DRAFT khi tạo mới
        HanjaRoot root = HanjaRoot.builder() // Builder tạo entity HanjaRoot
                .hanjaChar(cleanChar) // Chữ Hán
                .sinoVi(dto.getSinoVi().trim()) // Âm Hán Việt
                .koReading(dto.getKoReading().trim()) // Đọc tiếng Hàn
                .meaningVi(dto.getMeaningVi() != null ? dto.getMeaningVi().trim() : "") // Nghĩa tiếng Việt (null -> "")
                .audioUrl(dto.getAudioUrl() != null ? dto.getAudioUrl().trim() : "") // Link âm thanh (null -> "")
                .sortOrder(dto.getSortOrder() != null ? dto.getSortOrder() : (short) 0) // Thứ tự (null -> 0)
                .status("DRAFT") // Trạng thái DRAFT
                .build(); // Tạo object

        HanjaRoot savedRoot = hanjaRootRepository.save(root); // Lưu DB, nhận entity có id

        // Save related words nếu có
        if (dto.getRelatedWords() != null && !dto.getRelatedWords().isEmpty()) { // Có danh sách từ liên quan
            saveRelatedWords(savedRoot, dto.getRelatedWords()); // Hàm phụ saveRelatedWords(): tạo/cập nhật từ vựng và bảng nối → HanjaServiceImpl.saveRelatedWords() dòng 343
        }

        return convertToDTO(savedRoot); // Trả DTO mới về controller → HanjaServiceImpl.convertToDTO() dòng 390
    }

    // ===== CẬP NHẬT CHỮ HÁN GỐC =====
    // Gọi từ ContentHanjaController (form sửa). Chỉ cập nhật các trường được gửi lên (khác null).
    @Override
    @Transactional // chạy trong giao dịch DB
    public HanjaRootDTO updateHanjaRoot(Integer id, HanjaRootDTO dto) { // hàm updateHanjaRoot: cập nhật Hán tự gốc (trả HanjaRootDTO)
        HanjaRoot root = hanjaRootRepository.findById(id) // Lấy chữ Hán theo id
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy từ Hán Việt có ID: " + id)); // Không có -> lỗi

        String cleanChar = dto.getHanjaChar() != null ? dto.getHanjaChar().trim() : root.getHanjaChar(); // Chữ Hán mới (không gửi thì giữ cũ)
        if (!root.getHanjaChar().equalsIgnoreCase(cleanChar) && hanjaRootRepository.existsByHanjaChar(cleanChar)) { // Đổi sang chữ khác mà chữ đó đã tồn tại → HanjaRootRepository.existsByHanjaChar() dòng 21
            throw new IllegalArgumentException("Chữ Hán '" + cleanChar + "' đã tồn tại!"); // Báo trùng
        }

        root.setHanjaChar(cleanChar); // Gán chữ Hán
        if (dto.getSinoVi() != null) root.setSinoVi(dto.getSinoVi().trim()); // Âm Hán Việt
        if (dto.getKoReading() != null) root.setKoReading(dto.getKoReading().trim()); // Đọc tiếng Hàn
        if (dto.getMeaningVi() != null) root.setMeaningVi(dto.getMeaningVi().trim()); // Nghĩa
        if (dto.getAudioUrl() != null) root.setAudioUrl(dto.getAudioUrl().trim()); // Âm thanh
        if (dto.getSortOrder() != null) root.setSortOrder(dto.getSortOrder()); // Thứ tự
        if (dto.getStatus() != null && !dto.getStatus().trim().isEmpty()) { // Có gửi trạng thái
            root.setStatus(dto.getStatus().trim().toUpperCase()); // Gán trạng thái viết hoa (ACTIVE/DRAFT)
        }

        HanjaRoot savedRoot = hanjaRootRepository.save(root); // Lưu DB

        // Chỉ cập nhật từ liên quan nếu explicitly cung cấp mảng (không null)
        if (dto.getRelatedWords() != null && !dto.getRelatedWords().isEmpty()) { // Có gửi danh sách từ liên quan (không rỗng)
            hanjaRootWordRepository.deleteByRootId(savedRoot.getId()); // Xóa toàn bộ liên kết cũ của chữ Hán → HanjaRootWordRepository.deleteByRootId() dòng 24
            saveRelatedWords(savedRoot, dto.getRelatedWords()); // Tạo lại liên kết theo danh sách mới → HanjaServiceImpl.saveRelatedWords() dòng 343
        }

        return convertToDTO(savedRoot); // Trả DTO đã cập nhật → HanjaServiceImpl.convertToDTO() dòng 390
    }

    // ===== BẬT/TẮT TRẠNG THÁI CHỮ HÁN (ACTIVE <-> DRAFT) =====
    // Gọi từ ContentHanjaController/ContentPortalController (nút chuyển trạng thái).
    @Override
    @Transactional // chạy trong giao dịch DB
    public HanjaRootDTO toggleRootStatus(Integer id) { // hàm toggleRootStatus: bật/tắt gốc trạng thái (trả HanjaRootDTO)
        HanjaRoot root = hanjaRootRepository.findById(id) // Lấy chữ Hán
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy từ Hán Việt có ID: " + id));
        if ("ACTIVE".equalsIgnoreCase(root.getStatus())) { // Đang ACTIVE
            root.setStatus("DRAFT"); // -> DRAFT (ẩn với học viên)
        } else {
            root.setStatus("ACTIVE"); // Ngược lại -> ACTIVE (hiện với học viên)
        }
        HanjaRoot savedRoot = hanjaRootRepository.save(root); // Lưu DB
        return convertToDTO(savedRoot); // Trả DTO → HanjaServiceImpl.convertToDTO() dòng 390
    }

    // ===== XÓA CHỮ HÁN GỐC =====
    // [Luồng] Gọi từ: ContentHanjaController.deleteRoot() dòng 265
    @Override
    @Transactional // chạy trong giao dịch DB
    public void deleteHanjaRoot(Integer id) { // hàm deleteHanjaRoot: xóa Hán tự gốc
        if (!hanjaRootRepository.existsById(id)) { // Không tồn tại
            throw new IllegalArgumentException("Không tìm thấy từ Hán Việt có ID: " + id); // Báo lỗi
        }
        hanjaRootWordRepository.deleteByRootId(id); // Xóa các liên kết trong bảng nối trước (tránh lỗi khóa ngoại) → HanjaRootWordRepository.deleteByRootId() dòng 24
        hanjaRootRepository.deleteById(id); // Xóa chữ Hán
    }

    // ===== DANH SÁCH TỪ LIÊN QUAN CỦA 1 CHỮ HÁN =====
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaWords() dòng 326, ContentHanjaController.getWordsForRoot() dòng 373
    @Override
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public List<HanjaWordDTO> getWordsByRootId(Integer rootId) { // hàm getWordsByRootId: lấy từ theo gốc id (trả List<HanjaWordDTO>)
        List<HanjaWordDTO> words = new ArrayList<>(); // Danh sách trả về
        List<HanjaRootWord> links = hanjaRootWordRepository.findByHanjaRootId(rootId); // Lấy các dòng bảng nối của chữ Hán → HanjaRootWordRepository.findByHanjaRootId() dòng 19
        for (HanjaRootWord link : links) { // Duyệt từng liên kết
            Vocabulary v = link.getVocabulary(); // Từ vựng được liên kết
            if (v != null) { // Bỏ liên kết hỏng
                words.add(HanjaWordDTO.builder() // Tạo HanjaWordDTO từ dữ liệu từ vựng + chữ Hán ghép
                        .vocabularyId(v.getId())
                        .hanjaWord(link.getHanjaWord()) // gọi tiếp hanjaWord()
                        .word(v.getWord()) // gọi tiếp word()
                        .sinoVi(v.getSinoVi()) // gọi tiếp sinoVi()
                        .meaningVi(v.getMeaningVi()) // gọi tiếp meaningVi()
                        .audioUrl(v.getAudioUrl()) // gọi tiếp audioUrl()
                        .status(v.getStatus()) // gọi tiếp status()
                        .build()); // tạo đối tượng
            }
        }
        return words; // Trả về controller
    }

    // ===== THÊM 1 TỪ LIÊN QUAN CHO CHỮ HÁN =====
    // Gọi từ ContentHanjaController (form thêm từ). Tạo bản ghi từ vựng mới + liên kết vào bảng nối.
    @Override
    @Transactional // chạy trong giao dịch DB
    public HanjaWordDTO createWord(Integer rootId, HanjaWordDTO dto) { // hàm createWord: tạo từ (trả HanjaWordDTO)
        HanjaRoot root = hanjaRootRepository.findById(rootId) // Lấy chữ Hán gốc
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy chữ Hán gốc có ID: " + rootId));
        if (dto.getWord() == null || dto.getWord().trim().isEmpty()) { // Thiếu từ tiếng Hàn
            throw new IllegalArgumentException("Vui lòng nhập Từ tiếng Hàn!"); // báo lỗi: Vui lòng nhập Từ tiếng Hàn!
        }
        if (dto.getHanjaWord() == null || dto.getHanjaWord().trim().isEmpty()) { // Thiếu chữ Hán ghép
            throw new IllegalArgumentException("Vui lòng nhập Chữ Hán ghép!"); // báo lỗi: Vui lòng nhập Chữ Hán ghép!
        }
        if (dto.getSinoVi() == null || dto.getSinoVi().trim().isEmpty()) { // Thiếu âm Hán Việt
            throw new IllegalArgumentException("Vui lòng nhập Âm Hán Việt!"); // báo lỗi: Vui lòng nhập Âm Hán Việt!
        }
        if (dto.getMeaningVi() == null || dto.getMeaningVi().trim().isEmpty()) { // Thiếu nghĩa
            throw new IllegalArgumentException("Vui lòng nhập Nghĩa tiếng Việt!"); // báo lỗi: Vui lòng nhập Nghĩa tiếng Việt!
        }

        String koWord = dto.getWord().trim(); // Từ tiếng Hàn
        String hanjaWord = dto.getHanjaWord().trim(); // Chữ Hán ghép (VD 學校)
        String rootChar = root.getHanjaChar() != null ? root.getHanjaChar().trim() : ""; // Chữ Hán gốc (VD 學)
        if (!rootChar.isEmpty() && !hanjaWord.contains(rootChar)) { // Chữ ghép phải chứa chữ gốc
            throw new IllegalArgumentException("Chữ Hán ghép bắt buộc phải chứa chữ Hán gốc '" + rootChar + "'!"); // Báo lỗi
        }

        String sinoVi = dto.getSinoVi().trim(); // Âm Hán Việt
        String meaningVi = dto.getMeaningVi().trim(); // Nghĩa
        String audioUrl = dto.getAudioUrl() != null ? dto.getAudioUrl().trim() : ""; // Âm thanh
        // Mặc định từ mới cũng luôn là DRAFT
        String status = dto.getStatus() != null && !dto.getStatus().trim().isEmpty() ? dto.getStatus().trim().toUpperCase() : "DRAFT"; // Trạng thái gửi lên hoặc DRAFT

        Vocabulary vocab = Vocabulary.builder() // Builder tạo entity Vocabulary
                .topicId(1) // Chủ đề mặc định id 1
                .level((short) 1) // Cấp mặc định 1
                .word(koWord)
                .hanja(hanjaWord) // gọi tiếp hanja()
                .sinoVi(sinoVi) // gọi tiếp sinoVi()
                .meaningVi(meaningVi) // gọi tiếp meaningVi()
                .audioUrl(audioUrl) // gọi tiếp audioUrl()
                .status(status) // gọi tiếp status()
                .build(); // tạo đối tượng
        vocab = vocabularyRepository.save(vocab); // Lưu từ vựng, nhận id

        HanjaRootWordId linkId = new HanjaRootWordId(root.getId(), vocab.getId()); // Khóa kép (rootId, vocabId)
        HanjaRootWord link = HanjaRootWord.builder() // Builder tạo liên kết
                .id(linkId)
                .hanjaRoot(root) // gọi tiếp hanjaRoot()
                .vocabulary(vocab) // gọi tiếp vocabulary()
                .hanjaWord(hanjaWord) // Lưu chữ Hán ghép trên liên kết
                .build();
        hanjaRootWordRepository.save(link); // Lưu bảng nối

        return HanjaWordDTO.builder() // Trả DTO từ vừa tạo
                .vocabularyId(vocab.getId())
                .word(vocab.getWord()) // gọi tiếp word()
                .hanjaWord(hanjaWord) // gọi tiếp hanjaWord()
                .sinoVi(vocab.getSinoVi()) // gọi tiếp sinoVi()
                .meaningVi(vocab.getMeaningVi()) // gọi tiếp meaningVi()
                .audioUrl(vocab.getAudioUrl()) // gọi tiếp audioUrl()
                .status(vocab.getStatus()) // gọi tiếp status()
                .build(); // tạo đối tượng
    }

    // ===== CẬP NHẬT 1 TỪ LIÊN QUAN =====
    // [Luồng] Gọi từ: ContentHanjaController.updateWord() dòng 422
    @Override
    @Transactional // chạy trong giao dịch DB
    public HanjaWordDTO updateWord(Long vocabId, HanjaWordDTO dto) { // hàm updateWord: cập nhật từ (trả HanjaWordDTO)
        Vocabulary vocab = vocabularyRepository.findById(vocabId) // Lấy từ vựng theo id
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy từ vựng có ID: " + vocabId));

        if (dto.getWord() != null && !dto.getWord().trim().isEmpty()) { // Có gửi từ tiếng Hàn
            vocab.setWord(dto.getWord().trim()); // Cập nhật từ
        }
        if (dto.getHanjaWord() != null && !dto.getHanjaWord().trim().isEmpty()) { // Có gửi chữ Hán ghép
            vocab.setHanja(dto.getHanjaWord().trim()); // Cập nhật chữ Hán
        }
        if (dto.getSinoVi() != null) vocab.setSinoVi(dto.getSinoVi().trim()); // Âm Hán Việt
        if (dto.getMeaningVi() != null) vocab.setMeaningVi(dto.getMeaningVi().trim()); // Nghĩa
        if (dto.getAudioUrl() != null) vocab.setAudioUrl(dto.getAudioUrl().trim()); // Âm thanh
        if (dto.getStatus() != null && !dto.getStatus().trim().isEmpty()) { // Trạng thái
            vocab.setStatus(dto.getStatus().trim().toUpperCase()); // Viết hoa
        }
        vocab = vocabularyRepository.save(vocab); // Lưu DB

        return HanjaWordDTO.builder() // Trả DTO đã cập nhật
                .vocabularyId(vocab.getId())
                .word(vocab.getWord()) // gọi tiếp word()
                .hanjaWord(vocab.getHanja()) // gọi tiếp hanjaWord()
                .sinoVi(vocab.getSinoVi()) // gọi tiếp sinoVi()
                .meaningVi(vocab.getMeaningVi()) // gọi tiếp meaningVi()
                .audioUrl(vocab.getAudioUrl()) // gọi tiếp audioUrl()
                .status(vocab.getStatus()) // gọi tiếp status()
                .build(); // tạo đối tượng
    }

    // ===== GỠ 1 TỪ KHỎI CHỮ HÁN =====
    // Chỉ xóa liên kết trong bảng nối, bản ghi từ vựng vẫn giữ.
    // [Luồng] Gọi từ: ContentHanjaController.deleteWord() dòng 459
    @Override
    @Transactional // chạy trong giao dịch DB
    public void deleteWord(Integer rootId, Long vocabId) { // hàm deleteWord: xóa từ
        hanjaRootWordRepository.deleteByRootIdAndVocabId(rootId, vocabId); // Gọi HanjaRootWordRepository.deleteByRootIdAndVocabId() dòng 29
    }

    // ===== BẬT/TẮT TRẠNG THÁI 1 TỪ LIÊN QUAN =====
    // [Luồng] Gọi từ: ContentHanjaController.toggleWordStatus() dòng 494
    @Override
    @Transactional // chạy trong giao dịch DB
    public HanjaWordDTO toggleWordStatus(Long vocabId) { // hàm toggleWordStatus: bật/tắt từ trạng thái (trả HanjaWordDTO)
        Vocabulary vocab = vocabularyRepository.findById(vocabId) // Lấy từ vựng
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy từ vựng có ID: " + vocabId));
        if ("ACTIVE".equalsIgnoreCase(vocab.getStatus())) { // ACTIVE -> DRAFT
            vocab.setStatus("DRAFT");
        } else { // Ngược lại -> ACTIVE
            vocab.setStatus("ACTIVE"); // gọi vocab.setStatus()
        }
        vocab = vocabularyRepository.save(vocab); // Lưu DB

        return HanjaWordDTO.builder() // Trả DTO
                .vocabularyId(vocab.getId())
                .word(vocab.getWord()) // gọi tiếp word()
                .hanjaWord(vocab.getHanja()) // gọi tiếp hanjaWord()
                .sinoVi(vocab.getSinoVi()) // gọi tiếp sinoVi()
                .meaningVi(vocab.getMeaningVi()) // gọi tiếp meaningVi()
                .audioUrl(vocab.getAudioUrl()) // gọi tiếp audioUrl()
                .status(vocab.getStatus()) // gọi tiếp status()
                .build(); // tạo đối tượng
    }

    // Hàm phụ: lưu danh sách từ liên quan cho chữ Hán: tìm từ vựng theo (từ, chữ Hán) đã có thì cập nhật, chưa có thì tạo; rồi tạo liên kết
    private void saveRelatedWords(HanjaRoot root, List<HanjaWordDTO> wordDTOs) { // Gọi từ createHanjaRoot/updateHanjaRoot/importExcel
        for (HanjaWordDTO w : wordDTOs) { // Duyệt từng từ
            if (w.getWord() == null || w.getWord().trim().isEmpty()) { // Bỏ qua từ trống
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            String koWord = w.getWord().trim(); // Từ tiếng Hàn
            String hanjaWord = w.getHanjaWord() != null ? w.getHanjaWord().trim() : root.getHanjaChar(); // Chữ Hán ghép (thiếu thì dùng chữ gốc)

            // Find or create vocabulary
            Vocabulary vocab = vocabularyRepository.findFirstByWordAndHanja(koWord, hanjaWord) // Gọi VocabularyRepository.findFirstByWordAndHanja() dòng 34: tìm từ vựng đã có
                    .orElse(null);

            if (vocab == null) { // Chưa có -> tạo mới
                vocab = Vocabulary.builder() // Builder Vocabulary (chủ đề 1, cấp 1)
                        .topicId(1)
                        .level((short) 1) // gọi tiếp level()
                        .word(koWord) // gọi tiếp word()
                        .hanja(hanjaWord) // gọi tiếp hanja()
                        .sinoVi(w.getSinoVi() != null ? w.getSinoVi().trim() : "") // gọi tiếp sinoVi()
                        .meaningVi(w.getMeaningVi() != null ? w.getMeaningVi().trim() : "") // gọi tiếp meaningVi()
                        .audioUrl(w.getAudioUrl() != null ? w.getAudioUrl().trim() : "") // gọi tiếp audioUrl()
                        .status(w.getStatus() != null ? w.getStatus().trim().toUpperCase() : "ACTIVE") // Trạng thái gửi lên hoặc ACTIVE
                        .build();
                vocab = vocabularyRepository.save(vocab); // Lưu DB
            } else { // trường hợp còn lại
                // Update vocabulary info if provided
                if (w.getSinoVi() != null && !w.getSinoVi().isEmpty()) vocab.setSinoVi(w.getSinoVi().trim()); // Cập nhật âm Hán Việt nếu có
                if (w.getMeaningVi() != null && !w.getMeaningVi().isEmpty()) vocab.setMeaningVi(w.getMeaningVi().trim()); // Cập nhật nghĩa nếu có
                if (w.getAudioUrl() != null && !w.getAudioUrl().isEmpty()) vocab.setAudioUrl(w.getAudioUrl().trim()); // Cập nhật âm thanh nếu có
                vocab = vocabularyRepository.save(vocab); // Lưu DB
            }

            // Create link in hanja_root_words
            HanjaRootWordId linkId = new HanjaRootWordId(root.getId(), vocab.getId()); // Khóa kép
            HanjaRootWord link = HanjaRootWord.builder() // Builder liên kết
                    .id(linkId)
                    .hanjaRoot(root) // gọi tiếp hanjaRoot()
                    .vocabulary(vocab) // gọi tiếp vocabulary()
                    .hanjaWord(hanjaWord) // gọi tiếp hanjaWord()
                    .build(); // tạo đối tượng
            hanjaRootWordRepository.save(link); // Lưu bảng nối
        }
    }

    // Hàm phụ convertToDTO(): ghép HanjaRoot với Vocabulary qua bảng nối HanjaRootWord thành relatedWords cho giao diện.
    // Đây là mapper dùng chung: chỉ kiểm tra v != null, chưa lọc trạng thái từ liên quan; khác bộ lọc quiz phía dưới.
    // [Luồng] Gọi từ: HanjaServiceImpl.getAllHanjaRoots() dòng 69, HanjaServiceImpl.getHanjaRootById() dòng 80, HanjaServiceImpl.createHanjaRoot() dòng 121, HanjaServiceImpl.updateHanjaRoot() dòng 155, HanjaServiceImpl.toggleRootStatus() dòng 171, HanjaServiceImpl.getActiveHanjaRoots() dòng 1136
    private HanjaRootDTO convertToDTO(HanjaRoot root) {
        List<HanjaWordDTO> relatedWords = new ArrayList<>(); // Danh sách từ liên quan
        List<HanjaRootWord> links = hanjaRootWordRepository.findByHanjaRootId(root.getId()); // Lấy liên kết của chữ Hán → HanjaRootWordRepository.findByHanjaRootId() dòng 19
        for (HanjaRootWord link : links) { // Duyệt liên kết
            Vocabulary v = link.getVocabulary(); // Từ vựng
            if (v != null) { // Bỏ liên kết hỏng
                relatedWords.add(HanjaWordDTO.builder() // Tạo HanjaWordDTO
                        .vocabularyId(v.getId())
                        .hanjaWord(link.getHanjaWord()) // gọi tiếp hanjaWord()
                        .word(v.getWord()) // gọi tiếp word()
                        .sinoVi(v.getSinoVi()) // gọi tiếp sinoVi()
                        .meaningVi(v.getMeaningVi()) // gọi tiếp meaningVi()
                        .audioUrl(v.getAudioUrl()) // gọi tiếp audioUrl()
                        .status(v.getStatus()) // gọi tiếp status()
                        .build()); // tạo đối tượng
            }
        }

        return HanjaRootDTO.builder() // Builder HanjaRootDTO từ entity
                .id(root.getId())
                .hanjaChar(root.getHanjaChar()) // gọi tiếp hanjaChar()
                .sinoVi(root.getSinoVi()) // gọi tiếp sinoVi()
                .koReading(root.getKoReading()) // gọi tiếp koReading()
                .meaningVi(root.getMeaningVi()) // gọi tiếp meaningVi()
                .audioUrl(root.getAudioUrl()) // gọi tiếp audioUrl()
                .sortOrder(root.getSortOrder()) // gọi tiếp sortOrder()
                .status(root.getStatus()) // gọi tiếp status()
                .createdAt(root.getCreatedAt()) // gọi tiếp createdAt()
                .updatedAt(root.getUpdatedAt()) // gọi tiếp updatedAt()
                .relatedWords(relatedWords) // Gắn danh sách từ liên quan
                .build();
    }

    // ===== THỐNG KÊ (thẻ số liệu trên trang Content Manager) =====
    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 112, ContentPortalController.dashboard() dòng 176
    @Override
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public long getTotalRootsCount() { // hàm getTotalRootsCount: lấy tổng Roots đếm (trả long)
        return hanjaRootRepository.count(); // Tổng số chữ Hán
    }

    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 114
    @Override // ghi đè hàm của lớp cha / interface
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public long getActiveRootsCount() { // hàm getActiveRootsCount: lấy đang hoạt động Roots đếm (trả long)
        return hanjaRootRepository.countByStatus("ACTIVE"); // Số chữ Hán ACTIVE → HanjaRootRepository.countByStatus() dòng 39
    }

    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 116
    @Override // ghi đè hàm của lớp cha / interface
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public long getDraftRootsCount() { // hàm getDraftRootsCount: lấy Draft Roots đếm (trả long)
        return hanjaRootRepository.countByStatus("DRAFT"); // Số chữ Hán DRAFT → HanjaRootRepository.countByStatus() dòng 39
    }

    // [Luồng] Gọi từ: ContentHanjaController.viewHanjaManagement() dòng 118
    @Override // ghi đè hàm của lớp cha / interface
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public long getTotalRelatedWordsCount() { // hàm getTotalRelatedWordsCount: lấy tổng Related từ đếm (trả long)
        return hanjaRootWordRepository.count(); // Tổng số liên kết từ liên quan
    }

    // ===== TẠO FILE EXCEL MẪU IMPORT HÁN TỰ =====
    // Gọi từ ContentHanjaController (nút "Tải file mẫu"), trả mảng byte để gửi file .xlsx.
    @Override
    public byte[] exportTemplateExcel() { // hàm exportTemplateExcel: xuất file mẫu Excel (trả byte[])
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) { // Tạo workbook + bộ đệm
            Sheet sheet = workbook.createSheet("Kho Từ Hán Việt"); // Sheet dữ liệu

            // Title Style
            CellStyle headerStyle = workbook.createCellStyle(); // Style tiêu đề
            Font headerFont = workbook.createFont(); // Font tiêu đề
            headerFont.setBold(true); // Đậm
            headerFont.setColor(IndexedColors.WHITE.getIndex()); // Chữ trắng
            headerFont.setFontHeightInPoints((short) 11); // Cỡ 11
            headerStyle.setFont(headerFont); // Gán font
            headerStyle.setFillForegroundColor(IndexedColors.SEA_GREEN.getIndex()); // Nền xanh
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND); // Tô đặc
            headerStyle.setAlignment(HorizontalAlignment.CENTER); // Canh giữa ngang
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER); // Canh giữa dọc
            headerStyle.setBorderBottom(BorderStyle.THIN); // Viền dưới
            headerStyle.setBorderTop(BorderStyle.THIN); // Viền trên
            headerStyle.setBorderLeft(BorderStyle.THIN); // Viền trái
            headerStyle.setBorderRight(BorderStyle.THIN); // Viền phải

            // Instructions Style
            CellStyle noteStyle = workbook.createCellStyle(); // Style ghi chú
            Font noteFont = workbook.createFont(); // Font ghi chú
            noteFont.setItalic(true); // Nghiêng
            noteFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex()); // Màu xám
            noteStyle.setFont(noteFont); // Gán font

            // Header row
            Row headerRow = sheet.createRow(0); // Dòng tiêu đề
            headerRow.setHeightInPoints(28); // Chiều cao

            String[] columns = { // 5 cột của file mẫu
                    "Chữ Hán (*)", // tiếp chuỗi của dòng trên
                    "Âm Hán Việt (*)", // tiếp chuỗi của dòng trên
                    "Tiếng Hàn (*)", // tiếp chuỗi của dòng trên
                    "Âm thanh đọc", // tiếp chuỗi của dòng trên
                    "Từ liên quan (Hàn|Hán|Hán Việt|Nghĩa ; ...)" // tiếp chuỗi của dòng trên
            };

            for (int i = 0; i < columns.length; i++) { // Ghi tiêu đề
                Cell cell = headerRow.createCell(i); // cell = kết quả headerRow.createCell()
                cell.setCellValue(columns[i]); // gọi cell.setCellValue()
                cell.setCellStyle(headerStyle); // gọi cell.setCellStyle()
            }

            // Sample data rows (Đã bỏ cột Nghĩa gốc và Trạng thái)
            Object[][] sampleData = { // 5 dòng dữ liệu mẫu; cột 5 = từ liên quan "Hàn|Hán|Hán Việt|Nghĩa" cách nhau bởi ";"
                    {"學", "Học", "학", "", "학교|學校|học hiệu|trường học; 학생|學生|học sinh|học sinh; 대학|大學|đại học|trường đại học"}, // dòng dữ liệu mẫu
                    {"生", "Sinh", "생", "", "학생|學生|học sinh|học sinh; 선생님|先生|tiên sinh|giáo viên; 생활|生活|sinh hoạt|cuộc sống sinh hoạt"}, // dòng dữ liệu mẫu
                    {"人", "Nhân", "인", "", "인간|人間|nhân gian|loài người; 외국인|外國人|ngoại quốc nhân|người nước ngoài; 인기|人氣|nhân khí|sự nổi tiếng"}, // dòng dữ liệu mẫu
                    {"國", "Quốc", "국", "", "한국|韓國|hàn quốc|nước Hàn Quốc; 외국|外國|ngoại quốc|nước ngoài; 국가|國家|quốc gia|đất nước"}, // dòng dữ liệu mẫu
                    {"會", "Hội", "회", "", "회의|會議|hội nghị|cuộc họp; 사회|社會|xã hội|xã hội; 회사|會社|hội xã|công ty"} // dòng dữ liệu mẫu
            };

            CellStyle dataStyle = workbook.createCellStyle(); // Style ô dữ liệu có viền
            dataStyle.setBorderBottom(BorderStyle.THIN); // gọi dataStyle.setBorderBottom()
            dataStyle.setBorderTop(BorderStyle.THIN); // gọi dataStyle.setBorderTop()
            dataStyle.setBorderLeft(BorderStyle.THIN); // gọi dataStyle.setBorderLeft()
            dataStyle.setBorderRight(BorderStyle.THIN); // gọi dataStyle.setBorderRight()

            for (int r = 0; r < sampleData.length; r++) { // Ghi dòng mẫu
                Row row = sheet.createRow(r + 1); // row = kết quả sheet.createRow()
                row.setHeightInPoints(22); // Chiều cao dòng
                for (int c = 0; c < sampleData[r].length; c++) { // vòng lặp theo chỉ số
                    Cell cell = row.createCell(c); // cell = kết quả row.createCell()
                    cell.setCellValue((String) sampleData[r][c]); // Ghi giá trị
                    cell.setCellStyle(dataStyle); // gọi cell.setCellStyle()
                }
            }

            // Auto-size columns
            sheet.setColumnWidth(0, 15 * 256); // Độ rộng cột Chữ Hán
            sheet.setColumnWidth(1, 20 * 256); // Cột Âm Hán Việt
            sheet.setColumnWidth(2, 16 * 256); // Cột Tiếng Hàn
            sheet.setColumnWidth(3, 25 * 256); // Cột Âm thanh
            sheet.setColumnWidth(4, 75 * 256); // Cột Từ liên quan

            workbook.write(out); // Ghi workbook
            return out.toByteArray(); // Trả mảng byte
        } catch (Exception e) { // Lỗi
            throw new RuntimeException("Lỗi xuất file Excel mẫu: " + e.getMessage(), e); // Báo lỗi
        }
    }

    // ===== IMPORT EXCEL HÁN TỰ (lưu trực tiếp) =====
    // Đọc file, kiểm tra từng dòng (thiếu trường, trùng trong file, đã có trong DB), lưu các dòng hợp lệ ở trạng thái DRAFT.
    // Gọi từ ContentHanjaController (bước xác nhận import). Trả HanjaImportResultDTO thống kê để hiển thị.
    @Override
    @Transactional // Cả lần import trong 1 transaction
    public HanjaImportResultDTO importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) { // Chưa chọn file
            return HanjaImportResultDTO.builder() // Trả kết quả thất bại
                    .success(false)
                    .message("Vui lòng chọn file Excel (.xlsx hoặc .xls) để tải lên!") // gọi tiếp message()
                    .build(); // tạo đối tượng
        }

        HanjaImportResultDTO result = HanjaImportResultDTO.builder() // Kết quả mặc định thành công
                .success(true)
                .message("Phân tích và import dữ liệu hoàn tất") // gọi tiếp message()
                .build(); // tạo đối tượng

        Set<String> seenInFile = new HashSet<>(); // Chữ Hán đã gặp trong file
        List<HanjaRootDTO> validToSave = new ArrayList<>(); // Danh sách dòng hợp lệ cần lưu

        try (InputStream is = file.getInputStream(); Workbook workbook = WorkbookFactory.create(is)) { // Mở workbook từ file upload
            Sheet sheet = workbook.getSheetAt(0); // Sheet đầu
            if (sheet == null) { // Không có sheet
                result.setSuccess(false); // gọi result.setSuccess()
                result.setMessage("File Excel không có dữ liệu!"); // gọi result.setMessage()
                return result; // trả result
            }

            int totalRows = 0; // Tổng dòng có dữ liệu
            int duplicateInFileCount = 0; // Số dòng trùng trong file
            int existingInDbCount = 0; // Số dòng đã có trong DB
            int errorCount = 0; // Số dòng lỗi

            int rowCount = sheet.getLastRowNum(); // Chỉ số dòng cuối
            for (int r = 1; r <= rowCount; r++) { // Duyệt từ dòng 2
                Row row = sheet.getRow(r); // Dòng hiện tại
                if (row == null) continue; // Dòng trống hoàn toàn

                String hanjaChar = getCellString(row.getCell(0)); // Hàm phụ getCellString(): đọc ô thành chuỗi; cột 0 = Chữ Hán → HanjaServiceImpl.getCellString() dòng 939
                String sinoVi = getCellString(row.getCell(1)); // Cột 1 = Âm Hán Việt → HanjaServiceImpl.getCellString() dòng 939
                String koReading = getCellString(row.getCell(2)); // Cột 2 = Tiếng Hàn → HanjaServiceImpl.getCellString() dòng 939

                // If empty row, skip
                if (hanjaChar.isEmpty() && sinoVi.isEmpty() && koReading.isEmpty()) { // Cả 3 trống -> bỏ qua
                    continue; // bỏ qua, xét phần tử tiếp theo
                }

                totalRows++; // Đếm dòng có dữ liệu

                // Validation 1: Required fields (Chữ Hán, Âm Hán Việt, Tiếng Hàn)
                if (hanjaChar.isEmpty() || sinoVi.isEmpty() || koReading.isEmpty()) { // Thiếu trường bắt buộc
                    errorCount++; // Tăng lỗi
                    result.getErrorDetails().add("Dòng " + (r + 1) + ": Thiếu trường bắt buộc (Chữ Hán, Âm Hán Việt, Tiếng Hàn)"); // Ghi chi tiết lỗi kèm số dòng Excel
                    continue;
                }

                String upperChar = hanjaChar.trim(); // Chữ Hán đã cắt khoảng trắng

                // Validation 2: Duplicate in this Excel file
                if (seenInFile.contains(upperChar)) { // Trùng trong file
                    duplicateInFileCount++; // Tăng đếm
                    result.getDuplicateInFileDetails().add("Dòng " + (r + 1) + ": Từ Hán '" + upperChar + "' (" + sinoVi + ") bị trùng lặp trong file Excel"); // Ghi chi tiết
                    continue;
                }
                seenInFile.add(upperChar); // Đánh dấu đã gặp

                // Validation 3: Already exists in Database
                if (hanjaRootRepository.existsByHanjaChar(upperChar)) { // Đã có trong DB → HanjaRootRepository.existsByHanjaChar() dòng 21
                    existingInDbCount++; // Tăng đếm
                    result.getExistingInDbDetails().add("Dòng " + (r + 1) + ": Từ Hán '" + upperChar + "' (" + sinoVi + ") đã tồn tại trong hệ thống"); // Ghi chi tiết
                    continue;
                }

                // Parse audio and related words flexibly
                String audioUrl = ""; // Link âm thanh
                String relatedRaw = ""; // Chuỗi từ liên quan thô
                String col3 = getCellString(row.getCell(3)); // Cột 4 → HanjaServiceImpl.getCellString() dòng 939
                String col4 = getCellString(row.getCell(4)); // Cột 5 → HanjaServiceImpl.getCellString() dòng 939
                String col5 = getCellString(row.getCell(5)); // Cột 6 (định dạng cũ) → HanjaServiceImpl.getCellString() dòng 939
                String col6 = getCellString(row.getCell(6)); // Cột 7 (định dạng cũ) → HanjaServiceImpl.getCellString() dòng 939

                if (col3.contains("|")) { // Tự nhận dạng định dạng file: cột chứa "|" là cột từ liên quan
                    // col3 is related words
                    relatedRaw = col3; // Cột 4 là từ liên quan
                } else if (col4.contains("|")) { // Định dạng 5 cột (file mẫu hiện tại)
                    // 5-column format: 0:char, 1:sino, 2:reading, 3:audio, 4:related
                    audioUrl = col3; // Cột 4 là âm thanh
                    relatedRaw = col4; // Cột 5 là từ liên quan
                } else if (col6.contains("|") || !col6.isEmpty()) { // Định dạng cũ 7 cột
                    // 7-column format: 0:char, 1:sino, 2:reading, 3:meaning, 4:status, 5:audio, 6:related
                    audioUrl = col5; // Âm thanh ở cột 6
                    relatedRaw = col6; // Từ liên quan ở cột 7
                } else { // Mặc định
                    audioUrl = col3; // Âm thanh cột 4
                    relatedRaw = col4; // Từ liên quan cột 5
                }

                // Parse related words: 학교|學校|học hiệu|trường học; ...
                List<HanjaWordDTO> relatedWords = new ArrayList<>(); // Danh sách từ liên quan đã tách
                if (!relatedRaw.isEmpty()) { // Có dữ liệu
                    String[] items = relatedRaw.split(";"); // Tách các từ theo ";"
                    for (String item : items) { // Duyệt từng mục
                        String trimmed = item.trim(); // Cắt khoảng trắng
                        if (trimmed.isEmpty()) continue; // Bỏ mục rỗng
                        String[] parts = trimmed.split("\\|"); // Tách 4 phần theo "|": Hàn|Hán|Hán Việt|Nghĩa
                        String rWord = parts.length > 0 ? parts[0].trim() : ""; // Từ tiếng Hàn
                        String rHanja = parts.length > 1 ? parts[1].trim() : upperChar; // Chữ Hán ghép (thiếu -> chữ gốc)
                        String rSino = parts.length > 2 ? parts[2].trim() : ""; // Âm Hán Việt
                        String rMeaning = parts.length > 3 ? parts[3].trim() : ""; // Nghĩa

                        if (!rWord.isEmpty()) { // Có từ tiếng Hàn
                            relatedWords.add(HanjaWordDTO.builder() // Thêm HanjaWordDTO
                                    .word(rWord)
                                    .hanjaWord(rHanja) // gọi tiếp hanjaWord()
                                    .sinoVi(rSino) // gọi tiếp sinoVi()
                                    .meaningVi(rMeaning) // gọi tiếp meaningVi()
                                    .status("DRAFT") // Mặc định từ liên quan cũng là DRAFT
                                    .build());
                        }
                    }
                }

                HanjaRootDTO validDTO = HanjaRootDTO.builder() // DTO chữ Hán hợp lệ cần lưu
                        .hanjaChar(upperChar)
                        .sinoVi(sinoVi.trim()) // gọi tiếp sinoVi()
                        .koReading(koReading.trim()) // gọi tiếp koReading()
                        .meaningVi("") // gọi tiếp meaningVi()
                        .status("DRAFT") // Luôn là Bản nháp/Ẩn (DRAFT)
                        .audioUrl(audioUrl.trim())
                        .relatedWords(relatedWords) // gọi tiếp relatedWords()
                        .build(); // tạo đối tượng

                validToSave.add(validDTO); // Thêm vào danh sách lưu
            }

            // Save valid items into database
            int successCount = 0; // Số chữ Hán lưu thành công
            for (HanjaRootDTO dto : validToSave) { // Lưu từng chữ Hán hợp lệ
                createHanjaRoot(dto); // Gọi createHanjaRoot() (ở trên): kiểm tra và lưu chữ Hán + từ liên quan → HanjaServiceImpl.createHanjaRoot() dòng 88
                successCount++; // Tăng đếm
                result.getSuccessDetails().add("Thêm thành công: " + dto.getHanjaChar() + " (" + dto.getSinoVi() + " - " + dto.getKoReading() + ")"); // Ghi chi tiết thành công
            }

            result.setTotalRows(totalRows); // Ghi các số liệu thống kê vào kết quả
            result.setDuplicateInFileCount(duplicateInFileCount); // gọi result.setDuplicateInFileCount()
            result.setExistingInDbCount(existingInDbCount); // gọi result.setExistingInDbCount()
            result.setErrorCount(errorCount); // gọi result.setErrorCount()
            result.setSuccessCount(successCount); // gọi result.setSuccessCount()

            if (successCount == 0 && (duplicateInFileCount > 0 || existingInDbCount > 0 || errorCount > 0)) { // Không thêm được gì mà có trùng/lỗi
                result.setMessage("Không có từ mới nào được thêm. Vui lòng kiểm tra các từ bị trùng hoặc lỗi bên dưới."); // Thông báo không có từ mới
            } else {
                result.setMessage("Đã import thành công " + successCount + "/" + totalRows + " từ vào hệ thống."); // Thông báo số đã import
            }

            return result; // Trả kết quả về controller

        } catch (Exception e) { // Lỗi đọc file
            result.setSuccess(false); // Đánh dấu thất bại
            result.setMessage("Lỗi xử lý file Excel: " + e.getMessage()); // Thông báo lỗi
            return result;
        }
    }

    // ===== XEM TRƯỚC IMPORT EXCEL HÁN TỰ (không ghi DB) =====
    // Phân loại từng dòng: hợp lệ / trùng trong file / đã có trong DB (kèm dữ liệu DB để đối chiếu) / thiếu trường.
    // Gọi từ ContentHanjaController khi upload file; client hiển thị và gửi lại các dòng hợp lệ cho confirmImport().
    @Override
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    public HanjaImportPreviewDTO previewImportExcel(MultipartFile file) { // hàm previewImportExcel: xem trước nhập Excel (trả HanjaImportPreviewDTO)
        if (file == null || file.isEmpty()) { // Chưa chọn file
            return HanjaImportPreviewDTO.builder() // trả HanjaImportPreviewDTO.builder()
                    .success(false) // gọi tiếp success()
                    .message("Vui lòng chọn file Excel (.xlsx hoặc .xls) để phân tích!") // gọi tiếp message()
                    .build(); // tạo đối tượng
        }

        HanjaImportPreviewDTO preview = HanjaImportPreviewDTO.builder() // Kết quả mặc định thành công
                .success(true)
                .message("Phân tích file hoàn tất. Vui lòng kiểm tra đối chiếu dữ liệu trước khi xác nhận lưu.") // gọi tiếp message()
                .build(); // tạo đối tượng

        Map<String, int[]> seenInFile = new HashMap<>(); // Chữ Hán -> [dòng xuất hiện đầu tiên]
        Map<String, String[]> seenDetails = new HashMap<>(); // Chữ Hán -> [Âm Hán Việt, Tiếng Hàn] của dòng đầu tiên
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // Định dạng ngày tạo khi hiển thị dữ liệu DB

        try (InputStream is = file.getInputStream(); Workbook workbook = WorkbookFactory.create(is)) { // Mở workbook
            Sheet sheet = workbook.getSheetAt(0); // Sheet đầu
            if (sheet == null) { // Không có sheet
                preview.setSuccess(false); // gọi preview.setSuccess()
                preview.setMessage("File Excel không có dữ liệu!"); // gọi preview.setMessage()
                return preview; // trả preview
            }

            int totalRows = 0; // Số dòng có dữ liệu
            int rowCount = sheet.getLastRowNum(); // Chỉ số dòng cuối

            for (int r = 1; r <= rowCount; r++) { // Duyệt từ dòng 2
                Row row = sheet.getRow(r); // Dòng hiện tại
                if (row == null) continue; // Bỏ dòng null

                String hanjaChar = getCellString(row.getCell(0)); // Cột Chữ Hán → HanjaServiceImpl.getCellString() dòng 939
                String sinoVi = getCellString(row.getCell(1)); // Cột Âm Hán Việt → HanjaServiceImpl.getCellString() dòng 939
                String koReading = getCellString(row.getCell(2)); // Cột Tiếng Hàn → HanjaServiceImpl.getCellString() dòng 939

                // If completely empty row, skip
                if (hanjaChar.isEmpty() && sinoVi.isEmpty() && koReading.isEmpty()) { // Dòng trống -> bỏ qua
                    continue; // bỏ qua, xét phần tử tiếp theo
                }

                totalRows++; // Đếm dòng
                int displayRow = r + 1; // 1-indexed row number as seen in Excel

                // Check 1: Required fields
                if (hanjaChar.isEmpty() || sinoVi.isEmpty() || koReading.isEmpty()) { // Thiếu trường bắt buộc
                    List<String> missingFields = new ArrayList<>(); // Danh sách trường thiếu
                    if (hanjaChar.isEmpty()) missingFields.add("Chữ Hán"); // Thiếu Chữ Hán
                    if (sinoVi.isEmpty()) missingFields.add("Âm Hán Việt"); // Thiếu Âm Hán Việt
                    if (koReading.isEmpty()) missingFields.add("Tiếng Hàn"); // Thiếu Tiếng Hàn

                    preview.getErrorRows().add(HanjaImportPreviewDTO.ErrorRowDetail.builder() // Thêm vào danh sách dòng lỗi
                            .rowIndex(displayRow)
                            .hanjaChar(hanjaChar) // gọi tiếp hanjaChar()
                            .sinoVi(sinoVi) // gọi tiếp sinoVi()
                            .koReading(koReading) // gọi tiếp koReading()
                            .errorMessage("Thiếu trường bắt buộc: " + String.join(", ", missingFields)) // gọi tiếp errorMessage()
                            .build()); // tạo đối tượng
                    continue; // bỏ qua, xét phần tử tiếp theo
                }

                String upperChar = hanjaChar.trim(); // Chữ Hán đã cắt khoảng trắng

                // Check 2: Duplicate in this Excel file
                if (seenInFile.containsKey(upperChar)) { // Đã gặp ở dòng trước trong file
                    int originalRow = seenInFile.get(upperChar)[0]; // Số dòng gặp đầu tiên
                    String[] origData = seenDetails.get(upperChar); // Dữ liệu dòng đầu tiên
                    preview.getDuplicateInFileRows().add(HanjaImportPreviewDTO.DuplicateInFileDetail.builder() // Thêm vào danh sách trùng trong file (kèm dòng gốc để so sánh)
                            .rowIndex(displayRow)
                            .hanjaChar(upperChar) // gọi tiếp hanjaChar()
                            .sinoVi(sinoVi.trim()) // gọi tiếp sinoVi()
                            .koReading(koReading.trim()) // gọi tiếp koReading()
                            .originalRowIndex(originalRow) // gọi tiếp originalRowIndex()
                            .originalSinoVi(origData != null && origData.length > 0 ? origData[0] : "") // gọi tiếp originalSinoVi()
                            .originalKoReading(origData != null && origData.length > 1 ? origData[1] : "") // gọi tiếp originalKoReading()
                            .build()); // tạo đối tượng
                    continue; // bỏ qua, xét phần tử tiếp theo
                }
                seenInFile.put(upperChar, new int[]{displayRow}); // Ghi nhớ dòng đầu tiên
                seenDetails.put(upperChar, new String[]{sinoVi.trim(), koReading.trim()}); // Ghi nhớ dữ liệu dòng đầu tiên

                // Check 3: Already exists in Database (Provide full source data for comparison!)
                Optional<HanjaRoot> existingOpt = hanjaRootRepository.findByHanjaChar(upperChar); // Gọi HanjaRootRepository.findByHanjaChar() dòng 18: đã có trong DB?
                if (existingOpt.isPresent()) { // Đã có
                    HanjaRoot dbRoot = existingOpt.get(); // Bản ghi DB
                    String formattedDate = dbRoot.getCreatedAt() != null ? dbRoot.getCreatedAt().format(dtf) : "N/A"; // Ngày tạo đã định dạng
                    int countWords = hanjaRootWordRepository.findByHanjaRootId(dbRoot.getId()).size(); // Số từ liên quan hiện có → HanjaRootWordRepository.findByHanjaRootId() dòng 19

                    preview.getExistingInDbRows().add(HanjaImportPreviewDTO.ExistingInDbDetail.builder() // Thêm vào danh sách đã có (dữ liệu file + dữ liệu DB)
                            .rowIndex(displayRow)
                            .fileHanjaChar(upperChar) // gọi tiếp fileHanjaChar()
                            .fileSinoVi(sinoVi.trim()) // gọi tiếp fileSinoVi()
                            .fileKoReading(koReading.trim()) // gọi tiếp fileKoReading()
                            .dbId(dbRoot.getId()) // gọi tiếp dbId()
                            .dbHanjaChar(dbRoot.getHanjaChar()) // gọi tiếp dbHanjaChar()
                            .dbSinoVi(dbRoot.getSinoVi()) // gọi tiếp dbSinoVi()
                            .dbKoReading(dbRoot.getKoReading()) // gọi tiếp dbKoReading()
                            .dbMeaningVi(dbRoot.getMeaningVi() != null ? dbRoot.getMeaningVi() : "") // gọi tiếp dbMeaningVi()
                            .dbStatus(dbRoot.getStatus()) // gọi tiếp dbStatus()
                            .dbRelatedWordsCount(countWords) // gọi tiếp dbRelatedWordsCount()
                            .dbCreatedAt(formattedDate) // gọi tiếp dbCreatedAt()
                            .build()); // tạo đối tượng
                    continue; // bỏ qua, xét phần tử tiếp theo
                }

                // Parse audio and related words
                String audioUrl = ""; // Âm thanh
                String relatedRaw = ""; // Từ liên quan thô
                String col3 = getCellString(row.getCell(3)); // Cột 4 → HanjaServiceImpl.getCellString() dòng 939
                String col4 = getCellString(row.getCell(4)); // Cột 5 → HanjaServiceImpl.getCellString() dòng 939
                String col5 = getCellString(row.getCell(5)); // Cột 6 → HanjaServiceImpl.getCellString() dòng 939
                String col6 = getCellString(row.getCell(6)); // Cột 7 → HanjaServiceImpl.getCellString() dòng 939

                if (col3.contains("|")) { // Nhận dạng định dạng (giống importExcel)
                    relatedRaw = col3; // cập nhật relatedRaw
                } else if (col4.contains("|")) { // ngược lại, nếu col4.contains("|")
                    audioUrl = col3; // cập nhật audioUrl
                    relatedRaw = col4; // cập nhật relatedRaw
                } else if (col6.contains("|") || !col6.isEmpty()) { // ngược lại, nếu col6.contains("|") hoặc !col6 rỗng
                    audioUrl = col5; // cập nhật audioUrl
                    relatedRaw = col6; // cập nhật relatedRaw
                } else { // trường hợp còn lại
                    audioUrl = col3; // cập nhật audioUrl
                    relatedRaw = col4; // cập nhật relatedRaw
                }

                List<HanjaWordDTO> relatedWords = new ArrayList<>(); // Danh sách từ liên quan
                if (!relatedRaw.isEmpty()) { // Có dữ liệu
                    String[] items = relatedRaw.split(";"); // Tách theo ";"
                    for (String item : items) { // duyệt từng item trong items
                        String trimmed = item.trim(); // trimmed = kết quả item.trim()
                        if (trimmed.isEmpty()) continue; // nếu trimmed rỗng -> bỏ qua
                        String[] parts = trimmed.split("\\|"); // Tách "Hàn|Hán|Hán Việt|Nghĩa"
                        String rWord = parts.length > 0 ? parts[0].trim() : "";
                        String rHanja = parts.length > 1 ? parts[1].trim() : upperChar; // rHanja = parts.length > 1 ? parts[1].trim() : upperChar
                        String rSino = parts.length > 2 ? parts[2].trim() : ""; // rSino = parts.length > 2 ? parts[2].trim() : ""
                        String rMeaning = parts.length > 3 ? parts[3].trim() : ""; // rMeaning = parts.length > 3 ? parts[3].trim() : ""

                        if (!rWord.isEmpty()) { // Có từ tiếng Hàn
                            relatedWords.add(HanjaWordDTO.builder() // Thêm từ DRAFT
                                    .word(rWord)
                                    .hanjaWord(rHanja) // gọi tiếp hanjaWord()
                                    .sinoVi(rSino) // gọi tiếp sinoVi()
                                    .meaningVi(rMeaning) // gọi tiếp meaningVi()
                                    .status("DRAFT") // gọi tiếp status()
                                    .build()); // tạo đối tượng
                        }
                    }
                }

                HanjaRootDTO validDTO = HanjaRootDTO.builder() // DTO chữ Hán sẽ lưu (gửi kèm để client gửi lại khi xác nhận)
                        .hanjaChar(upperChar)
                        .sinoVi(sinoVi.trim()) // gọi tiếp sinoVi()
                        .koReading(koReading.trim()) // gọi tiếp koReading()
                        .meaningVi("") // gọi tiếp meaningVi()
                        .status("DRAFT") // gọi tiếp status()
                        .audioUrl(audioUrl.trim()) // gọi tiếp audioUrl()
                        .relatedWords(relatedWords) // gọi tiếp relatedWords()
                        .build(); // tạo đối tượng

                preview.getValidRows().add(HanjaImportPreviewDTO.ValidRowDetail.builder() // Thêm vào danh sách hợp lệ
                        .rowIndex(displayRow)
                        .hanjaChar(upperChar) // gọi tiếp hanjaChar()
                        .sinoVi(sinoVi.trim()) // gọi tiếp sinoVi()
                        .koReading(koReading.trim()) // gọi tiếp koReading()
                        .audioUrl(audioUrl.trim()) // gọi tiếp audioUrl()
                        .relatedWordsCount(relatedWords.size()) // gọi tiếp relatedWordsCount()
                        .rootDto(validDTO) // gọi tiếp rootDto()
                        .build()); // tạo đối tượng
            }

            preview.setTotalRows(totalRows); // Tổng dòng
            preview.setValidCount(preview.getValidRows().size()); // Số hợp lệ
            preview.setDuplicateInFileCount(preview.getDuplicateInFileRows().size()); // Số trùng trong file
            preview.setExistingInDbCount(preview.getExistingInDbRows().size()); // Số đã có trong DB
            preview.setErrorCount(preview.getErrorRows().size()); // Số lỗi

            return preview; // Trả kết quả JSON

        } catch (Exception e) { // Lỗi đọc file
            preview.setSuccess(false); // gọi preview.setSuccess()
            preview.setMessage("Lỗi phân tích file Excel: " + e.getMessage()); // gọi preview.setMessage()
            return preview; // trả preview
        }
    }

    // ===== XÁC NHẬN LƯU IMPORT HÁN TỰ =====
    // Lưu các chữ Hán client gửi lại sau bước xem trước; kiểm tra trùng lần nữa, luôn ép trạng thái DRAFT.
    // Gọi từ ContentHanjaController (nút "Xác nhận lưu"), trả Map để controller trả JSON.
    @Override
    @Transactional // chạy trong giao dịch DB
    public Map<String, Object> confirmImport(List<HanjaRootDTO> rootsToSave) { // hàm confirmImport: xác nhận nhập (trả Map<String, Object>)
        Map<String, Object> resp = new HashMap<>(); // Map kết quả
        if (rootsToSave == null || rootsToSave.isEmpty()) { // Không có dòng nào
            resp.put("success", false); // ghi khoá "success" vào resp
            resp.put("message", "Không có từ nào được chọn để lưu!"); // ghi khoá "message" vào resp
            resp.put("savedCount", 0); // ghi khoá "savedCount" vào resp
            return resp; // trả resp
        }

        int savedCount = 0; // Số đã lưu
        List<String> savedChars = new ArrayList<>(); // Chữ Hán đã lưu
        List<String> skippedChars = new ArrayList<>(); // Chữ Hán bị bỏ qua (đã tồn tại)

        for (HanjaRootDTO dto : rootsToSave) { // Duyệt từng chữ Hán
            if (dto.getHanjaChar() == null || dto.getHanjaChar().trim().isEmpty()) { // Bỏ dòng thiếu chữ Hán
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            String cleanChar = dto.getHanjaChar().trim(); // Chữ Hán sạch
            if (hanjaRootRepository.existsByHanjaChar(cleanChar)) { // Đã tồn tại (có thể do người khác thêm trong lúc xem trước) → HanjaRootRepository.existsByHanjaChar() dòng 21
                skippedChars.add(cleanChar); // Ghi bỏ qua
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            // Always ensure DRAFT status
            dto.setStatus("DRAFT"); // Ép DRAFT (không tin trạng thái client gửi)
            createHanjaRoot(dto); // Gọi createHanjaRoot(): lưu chữ Hán + từ liên quan → HanjaServiceImpl.createHanjaRoot() dòng 88
            savedCount++; // Tăng đếm
            savedChars.add(cleanChar); // Ghi nhận
        }

        resp.put("success", true); // Kết quả thành công
        resp.put("savedCount", savedCount); // Số đã lưu
        resp.put("savedChars", savedChars); // Danh sách đã lưu
        resp.put("skippedChars", skippedChars); // Danh sách bỏ qua
        resp.put("message", "Đã lưu thành công " + savedCount + " chữ Hán vào hệ thống ở trạng thái Bản nháp!"); // Thông báo
        return resp; // Trả về controller
    }

    // Hàm phụ: đọc 1 ô Excel thành chuỗi (chuỗi -> trim, số -> số nguyên, boolean -> "true/false", khác -> "")
    // [Luồng] Gọi từ: HanjaServiceImpl.importExcel() dòng 578, 579, 580 …, HanjaServiceImpl.previewImportExcel() dòng 741, 742, 743 …
    private String getCellString(Cell cell) {
        if (cell == null) return ""; // Ô null
        switch (cell.getCellType()) { // Theo kiểu ô
            case STRING: // trường hợp STRING
                return cell.getStringCellValue() != null ? cell.getStringCellValue().trim() : ""; // trả kết quả của cell.getStringCellValue()
            case NUMERIC: // trường hợp NUMERIC
                return String.valueOf((long) cell.getNumericCellValue()); // trả kết quả của cell.getNumericCellValue()
            case BOOLEAN: // trường hợp BOOLEAN
                return String.valueOf(cell.getBooleanCellValue()); // trả kết quả của cell.getBooleanCellValue()
            default: // các trường hợp khác
                return ""; // trả ""
        }
    }

    // ===== NẠP DỮ LIỆU MẪU KHI BẢNG TRỐNG =====
    // Gọi từ init() (@PostConstruct) khi ứng dụng khởi động.
    @Override
    @Transactional // chạy trong giao dịch DB
    public void seedInitialHanjaRootsIfEmpty() { // hàm seedInitialHanjaRootsIfEmpty: tạo dữ liệu mẫu Initial Hán tự Roots If Empty
        if (hanjaRootRepository.count() > 0) { // Đã có dữ liệu -> không seed
            return; // kết thúc hàm
        }

        // 32 Standard Hanja Roots from Prototype v21 / Spec v3
        Object[][] seeds = { // Danh sách chữ Hán mẫu: {chữ, Hán Việt, đọc Hàn, nghĩa, [từ liên quan: Hàn, Hán, Hán Việt, nghĩa]}
                {"學", "học", "학", "Học tập, trường học", new String[][]{ // dòng dữ liệu mẫu
                        {"학교", "學校", "học hiệu", "trường học"}, // dòng dữ liệu mẫu
                        {"학생", "學生", "học sinh", "học sinh"}, // dòng dữ liệu mẫu
                        {"대학", "大學", "đại học", "trường đại học"}, // dòng dữ liệu mẫu
                        {"과학", "科學", "khoa học", "khoa học"}, // dòng dữ liệu mẫu
                        {"학원", "學院", "học viện", "trung tâm học thêm"} // dòng dữ liệu mẫu
                }},
                {"生", "sinh", "생", "Sự sống, sinh sôi, phát sinh", new String[][]{ // dòng dữ liệu mẫu
                        {"학생", "學生", "học sinh", "học sinh"}, // dòng dữ liệu mẫu
                        {"선생님", "先生", "tiên sinh", "giáo viên"}, // dòng dữ liệu mẫu
                        {"생활", "生活", "sinh hoạt", "sinh hoạt, cuộc sống"}, // dòng dữ liệu mẫu
                        {"생각", "生覺", "sinh giác", "suy nghĩ, ý kiến"} // dòng dữ liệu mẫu
                }},
                {"人", "nhân", "인", "Con người, nhân cách", new String[][]{ // dòng dữ liệu mẫu
                        {"인간", "人間", "nhân gian", "loài người"}, // dòng dữ liệu mẫu
                        {"외국인", "外國人", "ngoại quốc nhân", "người nước ngoài"}, // dòng dữ liệu mẫu
                        {"인기", "人氣", "nhân khí", "sự nổi tiếng"}, // dòng dữ liệu mẫu
                        {"인사", "人事", "nhân sự", "chào hỏi, nhân sự"} // dòng dữ liệu mẫu
                }},
                {"國", "quốc", "국", "Đất nước, quốc gia", new String[][]{ // dòng dữ liệu mẫu
                        {"한국", "韓國", "hàn quốc", "Hàn Quốc"}, // dòng dữ liệu mẫu
                        {"외국", "外國", "ngoại quốc", "nước ngoài"}, // dòng dữ liệu mẫu
                        {"국가", "國家", "quốc gia", "quốc gia, đất nước"} // dòng dữ liệu mẫu
                }},
                {"會", "hội", "회", "Hội họp, tập hợp, đoàn thể", new String[][]{ // dòng dữ liệu mẫu
                        {"회의", "會議", "hội nghị", "cuộc họp"}, // dòng dữ liệu mẫu
                        {"사회", "社會", "xã hội", "xã hội"}, // dòng dữ liệu mẫu
                        {"회사", "會社", "hội xã", "công ty"} // dòng dữ liệu mẫu
                }},
                {"大", "đại", "대", "To lớn, vĩ đại", new String[][]{ // dòng dữ liệu mẫu
                        {"대학", "大學", "đại học", "đại học"}, // dòng dữ liệu mẫu
                        {"대통령", "大統領", "đại thống lĩnh", "tổng thống"}, // dòng dữ liệu mẫu
                        {"위대하다", "偉大", "vĩ đại", "vĩ đại"} // dòng dữ liệu mẫu
                }},
                {"電", "điện", "전", "Điện, điện lực, điện tử", new String[][]{ // dòng dữ liệu mẫu
                        {"전화", "電話", "điện thoại", "điện thoại"}, // dòng dữ liệu mẫu
                        {"전기", "電氣", "điện khí", "điện, điện năng"}, // dòng dữ liệu mẫu
                        {"전자", "電子", "điện tử", "thiết bị điện tử"} // dòng dữ liệu mẫu
                }},
                {"話", "thoại", "화", "Lời nói, đối thoại, câu chuyện", new String[][]{ // dòng dữ liệu mẫu
                        {"전화", "電話", "điện thoại", "điện thoại"}, // dòng dữ liệu mẫu
                        {"대화", "對話", "đối thoại", "đối thoại, trò chuyện"}, // dòng dữ liệu mẫu
                        {"이야기", "話", "thoại", "câu chuyện"} // dòng dữ liệu mẫu
                }},
                {"時", "thời", "시", "Thời gian, thời khắc, giờ", new String[][]{ // dòng dữ liệu mẫu
                        {"시간", "時間", "thời gian", "thời gian, tiếng đồng hồ"}, // dòng dữ liệu mẫu
                        {"시작", "始作", "thủy tác", "bắt đầu"}, // dòng dữ liệu mẫu
                        {"시험", "試驗", "thí nghiệm", "kỳ thi, bài kiểm tra"} // dòng dữ liệu mẫu
                }},
                {"間", "gian", "간", "Khoảng cách, ở giữa, thời hạn", new String[][]{ // dòng dữ liệu mẫu
                        {"시간", "時間", "thời gian", "thời gian"}, // dòng dữ liệu mẫu
                        {"인간", "人間", "nhân gian", "con người"}, // dòng dữ liệu mẫu
                        {"기간", "期間", "kỳ gian", "khoảng thời gian"} // dòng dữ liệu mẫu
                }},
                {"家", "gia", "가", "Gia đình, nhà, chuyên gia", new String[][]{ // dòng dữ liệu mẫu
                        {"가족", "家族", "gia tộc", "gia đình"}, // dòng dữ liệu mẫu
                        {"국가", "國家", "quốc gia", "quốc gia"}, // dòng dữ liệu mẫu
                        {"작가", "作家", "tác gia", "nhà văn, tác giả"} // dòng dữ liệu mẫu
                }},
                {"動", "động", "동", "Chuyển động, hành động, biến động", new String[][]{ // dòng dữ liệu mẫu
                        {"운동", "運動", "vận động", "thể thao, vận động"}, // dòng dữ liệu mẫu
                        {"활동", "活動", "hoạt động", "hoạt động"}, // dòng dữ liệu mẫu
                        {"이동", "移動", "di động", "di chuyển"} // dòng dữ liệu mẫu
                }},
                {"物", "vật", "물", "Đồ vật, sinh vật, vạn vật", new String[][]{ // dòng dữ liệu mẫu
                        {"물건", "物件", "vật kiện", "đồ vật, hàng hóa"}, // dòng dữ liệu mẫu
                        {"동물", "動物", "động vật", "động vật"}, // dòng dữ liệu mẫu
                        {"식물", "植物", "thực vật", "thực vật"} // dòng dữ liệu mẫu
                }},
                {"文", "văn", "문", "Chữ viết, văn chương, văn hóa", new String[][]{ // dòng dữ liệu mẫu
                        {"문화", "文化", "văn hóa", "văn hóa"}, // dòng dữ liệu mẫu
                        {"문자", "文字", "văn tự", "chữ viết, ký tự"}, // dòng dữ liệu mẫu
                        {"논문", "論文", "luận văn", "luận văn, bài báo khoa học"} // dòng dữ liệu mẫu
                }},
                {"化", "hóa", "화", "Biến đổi, chuyển hóa, thay đổi", new String[][]{ // dòng dữ liệu mẫu
                        {"문화", "文化", "văn hóa", "văn hóa"}, // dòng dữ liệu mẫu
                        {"변화", "變化", "biến hóa", "sự thay đổi"}, // dòng dữ liệu mẫu
                        {"현대화", "現代化", "hiện đại hóa", "hiện đại hóa"} // dòng dữ liệu mẫu
                }},
                {"心", "tâm", "심", "Trái tim, lòng dạ, tâm hồn", new String[][]{ // dòng dữ liệu mẫu
                        {"관심", "關心", "quan tâm", "sự quan tâm, hứng thú"}, // dòng dữ liệu mẫu
                        {"중심", "中心", "trung tâm", "trung tâm, trọng tâm"}, // dòng dữ liệu mẫu
                        {"안심", "安心", "an tâm", "yên tâm, an lòng"} // dòng dữ liệu mẫu
                }},
                {"安", "an", "안", "Bình an, yên ổn, an toàn", new String[][]{ // dòng dữ liệu mẫu
                        {"안전", "安全", "an toàn", "an toàn"}, // dòng dữ liệu mẫu
                        {"안심", "安心", "an tâm", "yên tâm"}, // dòng dữ liệu mẫu
                        {"불안", "不安", "bất an", "lo âu, bất an"} // dòng dữ liệu mẫu
                }},
                {"全", "toàn", "전", "Toàn bộ, vẹn toàn, đầy đủ", new String[][]{ // dòng dữ liệu mẫu
                        {"안전", "安全", "an toàn", "an toàn"}, // dòng dữ liệu mẫu
                        {"전부", "全部", "toàn bộ", "tất cả, toàn bộ"}, // dòng dữ liệu mẫu
                        {"완전", "完全", "hoàn toàn", "hoàn toàn, trọn vẹn"} // dòng dữ liệu mẫu
                }},
                {"社", "xã", "사", "Xã hội, đoàn thể, cơ quan", new String[][]{ // dòng dữ liệu mẫu
                        {"사회", "社會", "xã hội", "xã hội"}, // dòng dữ liệu mẫu
                        {"회사", "會社", "hội xã", "công ty"}, // dòng dữ liệu mẫu
                        {"사원", "社員", "xã viên", "nhân viên công ty"} // dòng dữ liệu mẫu
                }},
                {"新", "tân", "신", "Mới mẻ, tươi mới", new String[][]{ // dòng dữ liệu mẫu
                        {"신문", "新聞", "tân văn", "báo giấy"}, // dòng dữ liệu mẫu
                        {"신상품", "新商品", "tân thương phẩm", "sản phẩm mới"}, // dòng dữ liệu mẫu
                        {"혁신", "革新", "cách tân", "đổi mới, cải tiến"} // dòng dữ liệu mẫu
                }}
        };

        short sort = 1; // Thứ tự tăng dần
        for (Object[] item : seeds) { // Duyệt từng chữ Hán mẫu
            String hanjaChar = (String) item[0]; // Chữ Hán
            String sinoVi = (String) item[1]; // Âm Hán Việt
            String koReading = (String) item[2]; // Đọc tiếng Hàn
            String meaningVi = (String) item[3]; // Nghĩa
            String[][] words = (String[][]) item[4]; // Mảng từ liên quan

            HanjaRoot root = HanjaRoot.builder() // Builder chữ Hán ACTIVE
                    .hanjaChar(hanjaChar)
                    .sinoVi(sinoVi) // gọi tiếp sinoVi()
                    .koReading(koReading) // gọi tiếp koReading()
                    .meaningVi(meaningVi) // gọi tiếp meaningVi()
                    .sortOrder(sort++) // gọi tiếp sortOrder()
                    .status("ACTIVE") // gọi tiếp status()
                    .build(); // tạo đối tượng

            root = hanjaRootRepository.save(root); // Lưu DB

            for (String[] w : words) { // Duyệt từ liên quan
                String koWord = w[0]; // Từ Hàn
                String hanjaWord = w[1]; // Chữ Hán ghép
                String wSino = w[2]; // Hán Việt
                String wMeaning = w[3]; // Nghĩa

                Vocabulary vocab = vocabularyRepository.findFirstByWordAndHanja(koWord, hanjaWord) // Tìm từ vựng đã có → VocabularyRepository.findFirstByWordAndHanja() dòng 34
                        .orElse(null);

                if (vocab == null) { // Chưa có -> tạo mới ACTIVE
                    vocab = Vocabulary.builder() // cập nhật vocab
                            .topicId(1) // gọi tiếp topicId()
                            .level((short) 1) // gọi tiếp level()
                            .word(koWord) // gọi tiếp word()
                            .hanja(hanjaWord) // gọi tiếp hanja()
                            .sinoVi(wSino) // gọi tiếp sinoVi()
                            .meaningVi(wMeaning) // gọi tiếp meaningVi()
                            .status("ACTIVE") // gọi tiếp status()
                            .build(); // tạo đối tượng
                    vocab = vocabularyRepository.save(vocab); // Lưu từ vựng
                }

                HanjaRootWordId linkId = new HanjaRootWordId(root.getId(), vocab.getId()); // Khóa kép
                HanjaRootWord link = HanjaRootWord.builder() // Builder liên kết
                        .id(linkId)
                        .hanjaRoot(root) // gọi tiếp hanjaRoot()
                        .vocabulary(vocab) // gọi tiếp vocabulary()
                        .hanjaWord(hanjaWord) // gọi tiếp hanjaWord()
                        .build(); // tạo đối tượng
                hanjaRootWordRepository.save(link); // Lưu bảng nối
            }
        }
        System.out.println("Seeded " + seeds.length + " initial Hanja roots successfully!"); // Ghi log console
    }

    // ==========================================
    // LEARNER-FACING METHODS
    // ==========================================

    @Override
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    // ===== DANH SÁCH CHỮ HÁN CHO HỌC VIÊN ===== Lọc trạng thái ACTIVE ở cấp gốc và tìm theo query; convertToDTO dựng đủ dữ liệu để click gốc có thể hiển thị ngay. Gọi từ LearnerHanjaController/TheoryController.
    public List<HanjaRootDTO> getActiveHanjaRoots(String query) {
        // Only return ACTIVE roots for learner view
        List<HanjaRoot> roots = hanjaRootRepository.searchRoots(query, "ACTIVE"); // Chỉ lấy chữ Hán ACTIVE → HanjaRootRepository.searchRoots() dòng 36
        List<HanjaRootDTO> result = new ArrayList<>(); // Danh sách DTO
        for (HanjaRoot root : roots) { // Duyệt
            result.add(convertToDTO(root)); // Chuyển DTO kèm từ liên quan → HanjaServiceImpl.convertToDTO() dòng 390
        }
        return result; // Trả về controller
    }

    @Override // ghi đè hàm của lớp cha / interface
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    // ===== TẠO CÂU HỎI QUIZ HÁN TỰ ===== Quiz lấy gốc ACTIVE và từ liên quan ACTIVE có tiếng Hàn/nghĩa, tạo danh sách ứng viên và kho nghĩa nhiễu.
    // Shuffle ứng viên rồi lấy tối đa count; không tạo/lưu bản ghi lượt làm hoặc điểm vào DB. Gọi từ LearnerHanjaController.
    // Một Vocabulary có thể liên kết nhiều gốc nên danh sách hiện chưa bảo đảm không lặp vocabularyId.
    public List<HanjaQuizQuestionDTO> getRandomQuizQuestions(int count) {
        // Collect all active words with their roots
        List<HanjaRoot> activeRoots = hanjaRootRepository.searchRoots(null, "ACTIVE"); // Tất cả chữ Hán ACTIVE → HanjaRootRepository.searchRoots() dòng 36

        // Build a flat list of (word, root) pairs for quiz
        List<HanjaQuizQuestionDTO> allCandidates = new ArrayList<>(); // Danh sách câu hỏi ứng viên
        List<String> allMeanings = new ArrayList<>();  // pool for decoys

        for (HanjaRoot root : activeRoots) { // Duyệt chữ Hán
            List<HanjaRootWord> links = hanjaRootWordRepository.findByHanjaRootId(root.getId()); // Lấy từ liên quan → HanjaRootWordRepository.findByHanjaRootId() dòng 19
            for (HanjaRootWord link : links) { // Duyệt từng từ
                Vocabulary v = link.getVocabulary(); // Từ vựng
                if (v != null && "ACTIVE".equals(v.getStatus()) // Chỉ lấy từ ACTIVE có từ tiếng Hàn và nghĩa
                        && v.getWord() != null && !v.getWord().isEmpty()
                        && v.getMeaningVi() != null && !v.getMeaningVi().isEmpty()) { // tiếp biểu thức của dòng trên

                    HanjaQuizQuestionDTO q = HanjaQuizQuestionDTO.builder() // Tạo câu hỏi: hiển thị từ, đáp án đúng là nghĩa
                            .vocabularyId(v.getId())
                            .word(v.getWord()) // gọi tiếp word()
                            .hanjaWord(link.getHanjaWord()) // gọi tiếp hanjaWord()
                            .sinoVi(v.getSinoVi()) // gọi tiếp sinoVi()
                            .correctMeaning(v.getMeaningVi()) // gọi tiếp correctMeaning()
                            .audioUrl(v.getAudioUrl()) // gọi tiếp audioUrl()
                            .rootChar(root.getHanjaChar()) // gọi tiếp rootChar()
                            .rootSinoVi(root.getSinoVi()) // gọi tiếp rootSinoVi()
                            .build(); // tạo đối tượng
                    allCandidates.add(q); // Thêm ứng viên
                    allMeanings.add(v.getMeaningVi()); // Thêm nghĩa vào kho đáp án nhiễu
                }
            }
        }

        if (allCandidates.isEmpty()) { // Không có từ nào
            return new ArrayList<>(); // Trả danh sách rỗng
        }

        // Shuffle and limit
        Collections.shuffle(allCandidates); // Trộn ngẫu nhiên
        int actualCount = Math.min(count, allCandidates.size()); // Số câu thực tế
        List<HanjaQuizQuestionDTO> questions = new ArrayList<>(allCandidates.subList(0, actualCount)); // Lấy count câu đầu

        Random rng = new Random(); // Bộ sinh ngẫu nhiên

        for (HanjaQuizQuestionDTO q : questions) { // Tạo 4 lựa chọn cho từng câu
            String correct = q.getCorrectMeaning(); // Nghĩa đúng

            // Phần dưới loại nghĩa bằng đáp án đúng rồi lấy tối đa 3 nghĩa nhiễu; thiếu thì điền dấu —.
            // Lưu ý code hiện không distinct các nghĩa nhiễu: chú thích unique cũ không có bước bảo đảm tương ứng.
            // Trộn 4 lựa chọn, lưu correctChoiceIndex theo chỉ số 0..3 để frontend tự kiểm tra.
            // Pick 3 unique decoys (different from correct answer)
            List<String> decoyPool = new ArrayList<>(allMeanings); // Sao chép kho nghĩa
            decoyPool.remove(correct); // Bỏ 1 lần nghĩa đúng
            Collections.shuffle(decoyPool, rng); // Trộn

            List<String> choices = new ArrayList<>(); // Danh sách lựa chọn
            choices.add(correct); // Thêm đáp án đúng
            int addedDecoys = 0; // Đếm nghĩa nhiễu
            for (String d : decoyPool) { // Duyệt kho nhiễu
                if (!d.equals(correct)) { // Khác đáp án đúng
                    choices.add(d); // Thêm nhiễu
                    addedDecoys++; // cập nhật addedDecoys
                    if (addedDecoys == 3) break; // Đủ 3 thì dừng
                }
            }
            // Pad with generic decoys if not enough words in DB
            while (choices.size() < 4) { // Chưa đủ 4 lựa chọn
                choices.add("—"); // Điền "—"
            }

            // Shuffle choices and record correct index
            Collections.shuffle(choices, rng); // Trộn lựa chọn
            int correctIdx = choices.indexOf(correct); // Vị trí đáp án đúng sau khi trộn

            q.setChoices(choices); // Gán lựa chọn
            q.setCorrectChoiceIndex(correctIdx); // Gán chỉ số đáp án đúng
        }

        return questions; // Trả danh sách câu hỏi
    }

    @Override // ghi đè hàm của lớp cha / interface
    @Transactional(readOnly = true) // chạy trong giao dịch DB
    // ===== THỐNG KÊ KHO HÁN TỰ CHO HỌC VIÊN ===== Thống kê kho dùng chung: totalRoots/totalWords là tổng DB, activeRoots riêng gốc ACTIVE; không phải tiến độ cá nhân.
    // [Luồng] Gọi từ: LearnerHanjaController.getStats() dòng 100, TheoryController.hanja() dòng 358
    public Map<String, Object> getLearnerStats() {
        Map<String, Object> stats = new LinkedHashMap<>(); // Map giữ thứ tự
        stats.put("totalRoots", hanjaRootRepository.count()); // Tổng chữ Hán
        stats.put("activeRoots", hanjaRootRepository.countByStatus("ACTIVE")); // Chữ Hán ACTIVE → HanjaRootRepository.countByStatus() dòng 39
        stats.put("totalWords", hanjaRootWordRepository.count()); // Tổng liên kết từ
        return stats; // Trả về controller
    }
}
