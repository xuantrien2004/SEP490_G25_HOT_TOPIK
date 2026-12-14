package com.hottopik.service; // Gói service: lớp nghiệp vụ

import com.hottopik.dto.TopicDTO; // DTO chủ đề từ vựng (kèm số từ)
import com.hottopik.dto.TopikLevelSummaryDTO; // DTO tổng quan 1 cấp TOPIK (số chủ đề, số từ)
import com.hottopik.dto.VocabularyDTO; // DTO từ vựng
import com.hottopik.entity.Topic; // Entity chủ đề (bảng topics)
import com.hottopik.entity.Vocabulary; // Entity từ vựng (bảng vocabularies)
import com.hottopik.repository.TopicRepository; // Repository chủ đề
import com.hottopik.repository.VocabularyRepository; // Repository từ vựng
import com.hottopik.util.KoreanRomanizer; // Tiện ích phiên âm tiếng Hàn sang Latin
import jakarta.annotation.PostConstruct; // Chạy init() sau khi tạo bean
import org.springframework.beans.factory.annotation.Autowired; // Tiêm phụ thuộc
import org.springframework.stereotype.Service; // Đánh dấu Spring Bean tầng service
import org.springframework.transaction.annotation.Transactional; // Quản lý transaction

import java.time.LocalDateTime; // Thời điểm hiện tại
import java.time.format.DateTimeFormatter; // Định dạng ngày giờ
import java.util.*; // List, Map, Set, Comparator...
import java.util.concurrent.ConcurrentHashMap; // Map an toàn đa luồng (bộ nhớ đệm)
import java.util.concurrent.atomic.AtomicLong; // Bộ sinh id tăng dần an toàn đa luồng
import java.util.stream.Collectors; // Gom stream
import org.slf4j.Logger; // Ghi log
import org.slf4j.LoggerFactory; // Tạo logger

// Lớp VocabularyService: nghiệp vụ Kho từ vựng theo Cấp TOPIK 1-6 -> Chủ đề -> Từ.
// Thiết kế: đọc toàn bộ DB vào bộ nhớ đệm (vocabMap, topicMap) để truy vấn nhanh; mọi thao tác ghi đều ghi DB rồi cập nhật bộ nhớ đệm
// và phát sự kiện realtime qua VocabularySyncService để trang Content/Learner tự làm mới.
// Được gọi từ ContentVocabularyController, ContentPortalController (Content Manager) và TheoryController (học viên xem từ vựng).
@Service // Spring tạo 1 bean
public class VocabularyService {

    private static final Logger log = LoggerFactory.getLogger(VocabularyService.class); // Logger của lớp

    @Autowired(required = false) // Tiêm nếu có (không bắt buộc, để chạy được trong test)
    private VocabularyRepository vocabularyRepository; // Repository từ vựng

    @Autowired(required = false) // Tiêm nếu có
    private TopicRepository topicRepository; // Repository chủ đề

    @Autowired(required = false) // Tiêm nếu có
    private VocabularySyncService syncService; // Dịch vụ phát sự kiện thay đổi realtime

    private final Map<Long, VocabularyDTO> vocabMap = new ConcurrentHashMap<>(); // Bộ nhớ đệm: id -> từ vựng
    private final Map<String, TopicDTO> topicMap = new ConcurrentHashMap<>(); // Bộ nhớ đệm: "cấp_tên chủ đề" -> chủ đề
    private final Map<Integer, Boolean> levelStatusMap = new ConcurrentHashMap<>(); // Cấp TOPIK -> đang bật hay tắt
    private final AtomicLong vocabIdGen = new AtomicLong(100); // Sinh id tạm cho từ vựng in-memory
    private final AtomicLong topicIdGen = new AtomicLong(50); // Sinh id tạm cho chủ đề in-memory
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"); // Định dạng ngày giờ hiển thị

    // Khởi tạo bộ nhớ đệm từ vựng khi tạo bean không có Repository (dùng cho test độc lập).
    // ===== CONSTRUCTOR KHÔNG THAM SỐ (chỉ dữ liệu mẫu in-memory, dùng trong test) =====
    // [Luồng] Constructor: Spring tự tạo bean VocabularyService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public VocabularyService() {
        for (int i = 1; i <= 6; i++) { // Bật cả 6 cấp
            levelStatusMap.put(i, true); // gọi levelStatusMap.put()
        }
        initSampleDataInMemory(); // Hàm phụ initSampleDataInMemory(): nạp dữ liệu mẫu vào bộ nhớ đệm → VocabularyService.initSampleDataInMemory() dòng 251
    }

    // Constructor dùng cho unit test có inject mock/real Repository.
    // ===== CONSTRUCTOR CÓ REPOSITORY =====
    // [Luồng] Constructor: Spring tự tạo bean VocabularyService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    public VocabularyService(VocabularyRepository vocabularyRepository, TopicRepository topicRepository) {
        this(); // Gọi constructor không tham số (nạp mẫu)
        this.vocabularyRepository = vocabularyRepository; // Gán repository từ vựng
        this.topicRepository = topicRepository; // Gán repository chủ đề
        initDatabaseSync(); // Đồng bộ DB (seed nếu trống rồi nạp lại từ DB) → VocabularyService.initDatabaseSync() dòng 113
    }

    // Constructor chính của Spring Boot, nhận thêm VocabularySyncService để phát SSE.
    // ===== CONSTRUCTOR CHÍNH (Spring dùng) =====
    // [Luồng] Constructor: Spring tự tạo bean VocabularyService và tiêm (inject) các phụ thuộc qua đây khi khởi động
    @Autowired // Spring tiêm qua constructor này
    public VocabularyService(VocabularyRepository vocabularyRepository, TopicRepository topicRepository, VocabularySyncService syncService) {
        this(vocabularyRepository, topicRepository); // Gọi constructor có repository
        this.syncService = syncService; // Gán dịch vụ realtime
    }

    // Setter dịch vụ realtime (VocabularySyncService gọi để tránh vòng phụ thuộc)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public void setSyncService(VocabularySyncService syncService) {
        this.syncService = syncService; // Gán
    }

    // Phát sự kiện thay đổi từ vựng qua SSE (bỏ qua nếu chạy nền hoặc chưa có client).
    // ===== PHÁT SỰ KIỆN THAY ĐỔI REALTIME =====
    // action: loại thay đổi (VD "VOCAB_UPDATED"); payload: dữ liệu kèm theo. Gọi từ các method ghi bên dưới.
    public void broadcastChange(String action, Map<String, Object> payload) {
        if (syncService != null) { // Có dịch vụ realtime
            try { // bắt lỗi cho khối lệnh bên dưới
                syncService.broadcast(action, payload); // Gọi VocabularySyncService.broadcast() dòng 80: gửi sự kiện tới các trình duyệt đang mở
            } catch (Exception e) { // Lỗi phát sự kiện không ảnh hưởng nghiệp vụ
                // Bỏ qua lỗi broadcast để không làm gián đoạn luồng lưu dữ liệu chính.
            }
        }
    }

    // Tự động đồng bộ DB vào bộ nhớ ngay sau khi Spring khởi tạo bean xong.
    // Chạy sau khi Spring tiêm xong phụ thuộc
    // [Luồng] Spring tự gọi (khởi động / interceptor / cấu hình), không có lời gọi trực tiếp trong code
    @PostConstruct
    public void init() { // hàm init: khởi tạo
        if (vocabularyRepository != null && topicRepository != null) { // Có đủ repository
            initDatabaseSync(); // Đồng bộ lại từ DB → VocabularyService.initDatabaseSync() dòng 113
        }
    }

    // Chuẩn hóa khóa map cho chủ đề theo định dạng "<level>_<tên viết thường>".
    // Hàm phụ: khóa chủ đề trong topicMap = "cấp_tên viết thường"
    // [Luồng] Gọi từ: VocabularyService.reloadFromDatabase() dòng 186, 233, VocabularyService.registerTopicInMemory() dòng 356, VocabularyService.getTopic() dòng 442, VocabularyService.createTopic() dòng 457, VocabularyService.updateTopic() dòng 486, 493, VocabularyService.deleteTopic() dòng 533 … (+6 nơi khác)
    private String topicKey(int level, String name) {
        return level + "_" + (name != null ? name.trim().toLowerCase() : ""); // trả kết quả của name.trim()
    }

    // ===== ĐỒNG BỘ CSDL ===== Nếu chưa có dữ liệu từ vựng theo chủ đề thì tự động seed vào Database.
    // Sau đó đọc toàn bộ từ CSDL vào bộ nhớ để truy vấn nhanh và đồng bộ.
    // [Luồng] Gọi từ: VocabularyService.VocabularyService() dòng 65, VocabularyService.init() dòng 99
    @Transactional
    public synchronized void initDatabaseSync() { // synchronized: tránh 2 luồng đồng bộ cùng lúc
        if (vocabularyRepository == null || topicRepository == null) { // Thiếu repository (chạy test)
            return; // kết thúc hàm
        }

        // Nếu DB chưa có từ vựng nào gắn chủ đề -> tự động seed dữ liệu mẫu từ bộ nhớ xuống DB.
        try { // bắt lỗi cho khối lệnh bên dưới
            long existingCount = vocabularyRepository.findAll().stream() // Đếm từ vựng có chủ đề trong DB
                    .filter(v -> v.getTopic() != null && !v.getTopic().trim().isEmpty())
                    .count(); // đếm

            if (existingCount == 0) { // DB chưa có -> seed dữ liệu mẫu
                // Seed danh sách chủ đề mẫu xuống bảng topics (tránh trùng level + name).
                for (TopicDTO t : topicMap.values()) { // Ghi các chủ đề mẫu
                    if (!topicRepository.existsByLevelAndName(t.getTopikLevel(), t.getName())) { // Chưa có chủ đề này trong DB → TopicRepository.existsByLevelAndName() dòng 32
                        Topic entity = Topic.builder() // Builder entity chủ đề
                                .level(t.getTopikLevel())
                                .name(t.getName()) // gọi tiếp name()
                                .description(t.getDescription()) // gọi tiếp description()
                                .status(t.getStatus() != null ? t.getStatus() : "ACTIVE") // gọi tiếp status()
                                .build(); // tạo đối tượng
                        topicRepository.save(entity); // Lưu DB
                    }
                }

                // Seed danh sách từ vựng mẫu xuống bảng vocabularies.
                for (VocabularyDTO v : vocabMap.values()) { // Ghi các từ mẫu
                    Vocabulary entity = Vocabulary.builder() // Builder entity từ vựng
                            .word(v.getWord())
                            .romanization(v.getRomanization()) // gọi tiếp romanization()
                            .pos(v.getWordType()) // gọi tiếp pos()
                            .meaningVi(v.getMeaning()) // gọi tiếp meaningVi()
                            .level(v.getTopikLevel() != null ? v.getTopikLevel().shortValue() : 1) // gọi tiếp level()
                            .topic(v.getTopic()) // gọi tiếp topic()
                            .audioUrl(v.getAudioUrl()) // gọi tiếp audioUrl()
                            .exampleKr(v.getExampleKr()) // gọi tiếp exampleKr()
                            .exampleVi(v.getExampleVi()) // gọi tiếp exampleVi()
                            .status(v.getStatus() != null ? v.getStatus() : "ACTIVE") // gọi tiếp status()
                            .topicId(1) // gọi tiếp topicId()
                            .build(); // tạo đối tượng
                    vocabularyRepository.save(entity); // Lưu DB
                }
            }

            // Nạp ngược toàn bộ dữ liệu từ DB vào bộ nhớ đệm (vocabMap, topicMap, levelStatusMap).
            reloadFromDatabase(); // Nạp lại từ DB vào bộ nhớ đệm → VocabularyService.reloadFromDatabase() dòng 164
        } catch (Exception e) { // Lỗi DB
            System.err.println("VocabularyService DB Sync Warning: " + e.getMessage()); // In cảnh báo
        }
    }

    // ===== NẠP LẠI TỪ DB VÀO BỘ NHỚ ===== Tải lại toàn bộ dữ liệu từ Database vào bộ nhớ (xóa dữ liệu mẫu in-memory).
    // [Luồng] Gọi từ: VocabularyService.initDatabaseSync() dòng 156
    public synchronized void reloadFromDatabase() {
        if (vocabularyRepository == null || topicRepository == null) { // Thiếu repository
            return; // kết thúc hàm
        }

        vocabMap.clear(); // Xóa bộ nhớ đệm từ vựng
        topicMap.clear(); // Xóa bộ nhớ đệm chủ đề

        // 1. Tải topics từ DB
        List<Topic> dbTopics = topicRepository.findAll(); // Tất cả chủ đề trong DB
        Map<Integer, Boolean> levelHasTopic = new HashMap<>(); // Cấp -> có chủ đề không
        Map<Integer, Boolean> levelHasActiveTopic = new HashMap<>(); // Cấp -> có chủ đề ACTIVE không
        for (Topic t : dbTopics) { // Duyệt chủ đề
            TopicDTO dto = new TopicDTO( // Tạo TopicDTO (id, tên, cấp, mô tả, số từ 0, số từ ACTIVE 0, trạng thái)
                    t.getId(),
                    t.getName(), // gọi t.getName()
                    t.getLevel(), // gọi t.getLevel()
                    t.getDescription(), // gọi t.getDescription()
                    0, // tiếp câu lệnh của dòng trên
                    0, // tiếp câu lệnh của dòng trên
                    t.getStatus() != null ? t.getStatus() : "ACTIVE" // tiếp câu lệnh của dòng trên
            );
            topicMap.put(topicKey(t.getLevel(), t.getName()), dto); // Ghi vào topicMap → VocabularyService.topicKey() dòng 105
            int topicLevel = t.getLevel() != null ? t.getLevel() : 1; // Cấp của chủ đề
            levelHasTopic.put(topicLevel, true); // Đánh dấu cấp có chủ đề
            if ("ACTIVE".equalsIgnoreCase(dto.getStatus())) { // Chủ đề ACTIVE
                levelHasActiveTopic.put(topicLevel, true); // Đánh dấu cấp có chủ đề ACTIVE
            }
            if (t.getId() != null && t.getId() > topicIdGen.get()) { // Cập nhật bộ sinh id theo id lớn nhất
                topicIdGen.set(t.getId()); // gọi topicIdGen.set()
            }
        }
        for (int level = 1; level <= 6; level++) { // Tính trạng thái bật/tắt từng cấp
            if (levelHasTopic.containsKey(level)) { // Cấp có chủ đề
                levelStatusMap.put(level, levelHasActiveTopic.getOrDefault(level, false)); // Cấp bật khi có ít nhất 1 chủ đề ACTIVE
            }
        }

        // 2. Tải vocabularies từ DB
        List<Vocabulary> dbVocabs = vocabularyRepository.findAll(); // Tất cả từ vựng trong DB
        for (Vocabulary v : dbVocabs) { // Duyệt
            if (v.getTopic() == null || v.getTopic().trim().isEmpty()) { // Bỏ từ không có chủ đề (VD từ liên quan Hán tự)
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            int lvl = v.getLevel() != null ? v.getLevel().intValue() : 1; // Cấp
            String createdAtStr = v.getCreatedAt() != null ? v.getCreatedAt().format(FORMATTER) : LocalDateTime.now().format(FORMATTER); // Ngày tạo dạng chuỗi
            String updatedAtStr = v.getUpdatedAt() != null ? v.getUpdatedAt().format(FORMATTER) : LocalDateTime.now().format(FORMATTER); // Ngày cập nhật dạng chuỗi

            VocabularyDTO dto = new VocabularyDTO( // Tạo VocabularyDTO
                    v.getId(),
                    v.getWord(), // gọi v.getWord()
                    v.getRomanization(), // gọi v.getRomanization()
                    v.getMeaningVi(), // gọi v.getMeaningVi()
                    v.getPos() != null ? v.getPos() : "Danh từ", // gọi v.getPos()
                    lvl, // tiếp câu lệnh của dòng trên
                    v.getTopic(), // gọi v.getTopic()
                    v.getAudioUrl(), // gọi v.getAudioUrl()
                    v.getExampleKr(), // gọi v.getExampleKr()
                    v.getExampleVi(), // gọi v.getExampleVi()
                    v.getStatus() != null ? v.getStatus() : "ACTIVE", // gọi v.getStatus()
                    createdAtStr, // tiếp câu lệnh của dòng trên
                    updatedAtStr // tiếp câu lệnh của dòng trên
            );
            vocabMap.put(v.getId(), dto); // Ghi vào vocabMap
            if (v.getId() != null && v.getId() > vocabIdGen.get()) { // Cập nhật bộ sinh id
                vocabIdGen.set(v.getId()); // gọi vocabIdGen.set()
            }

            // Đảm bảo topic tồn tại trong topicMap
            String key = topicKey(lvl, v.getTopic()); // Khóa chủ đề của từ → VocabularyService.topicKey() dòng 105
            if (!topicMap.containsKey(key)) { // Chủ đề chưa có trong topicMap
                TopicDTO newTopicDto = new TopicDTO( // Tạo chủ đề ảo cho bộ nhớ đệm
                        topicIdGen.incrementAndGet(),
                        v.getTopic(), // gọi v.getTopic()
                        lvl, // tiếp câu lệnh của dòng trên
                        "Chủ đề " + v.getTopic(), // tiếp chuỗi của dòng trên
                        0, // tiếp câu lệnh của dòng trên
                        0, // tiếp câu lệnh của dòng trên
                        "ACTIVE" // tiếp chuỗi của dòng trên
                );
                topicMap.put(key, newTopicDto); // Ghi vào topicMap
            }
        }
    }

    // Hàm phụ: nạp dữ liệu mẫu (chủ đề + từ) vào bộ nhớ đệm; dùng khi DB trống để seed, hoặc khi chạy test
    // [Luồng] Gọi từ: VocabularyService.VocabularyService() dòng 56
    private void initSampleDataInMemory() {
        String now = LocalDateTime.now().minusDays(3).format(FORMATTER); // Ngày tạo mẫu (3 ngày trước)
        String updated = LocalDateTime.now().minusHours(2).format(FORMATTER); // Ngày cập nhật mẫu (2 giờ trước)

        // TOPIK 1
        registerTopicInMemory(1, "Gia đình", "Từ vựng về các thành viên và quan hệ gia đình"); // Hàm phụ registerTopicInMemory(): thêm chủ đề vào topicMap → VocabularyService.registerTopicInMemory() dòng 355
        // Mỗi addSampleInMemory(id, từ, phiên âm, nghĩa, loại từ, cấp, chủ đề, audio, ví dụ Hàn, ví dụ Việt, trạng thái, ngày tạo, ngày sửa)
        addSampleInMemory(1L, "가족", "ga-jok", "Gia đình", "Danh từ", 1, "Gia đình", null, // → VocabularyService.addSampleInMemory() dòng 365
                "우리 가족은 모두 네 명입니다.", "Gia đình tôi có tất cả 4 người.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(2L, "부모님", "bu-mo-nim", "Bố mẹ / Phụ huynh", "Danh từ", 1, "Gia đình", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "주말에 부모님 댁을 방문했습니다.", "Cuối tuần tôi đã về thăm nhà bố mẹ.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(3L, "어머니", "eo-meo-ni", "Mẹ", "Danh từ", 1, "Gia đình", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "어머니께서 맛있는 음식을 만들어 주셨어요.", "Mẹ đã nấu cho tôi những món ăn rất ngon.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(4L, "아버지", "a-beo-ji", "Bố", "Danh từ", 1, "Gia đình", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "아버지는 회사에 다니십니다.", "Bố tôi đang đi làm ở công ty.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(5L, "동생", "dong-saeng", "Em (trai / gái)", "Danh từ", 1, "Gia đình", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "제 동생은 지금 고등학생입니다.", "Em của tôi hiện đang là học sinh cấp ba.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        registerTopicInMemory(1, "Trường học & Giáo dục", "Từ vựng về trường lớp, học tập và đồ dùng học sinh"); // Chủ đề mẫu TOPIK 1 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(6L, "학교", "hak-gyo", "Trường học", "Danh từ", 1, "Trường học & Giáo dục", null, // → VocabularyService.addSampleInMemory() dòng 365
                "저는 매일 아침 8시에 학교에 갑니다.", "Tôi đến trường vào 8 giờ mỗi sáng.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(7L, "선생님", "seon-saeng-nim", "Thầy cô giáo", "Danh từ", 1, "Trường học & Giáo dục", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "선생님, 질문이 하나 있습니다.", "Thưa thầy cô, em có một câu hỏi ạ.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(8L, "공부하다", "gong-bu-ha-da", "Học tập", "Động từ", 1, "Trường học & Giáo dục", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "도서관에서 한국어를 열심히 공부합니다.", "Tôi chăm chỉ học tiếng Hàn ở thư viện.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(9L, "책상", "chaek-sang", "Bàn học", "Danh từ", 1, "Trường học & Giáo dục", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "책상 위에 한국어 책과 공책이 있어요.", "Trên bàn học có sách và vở tiếng Hàn.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        registerTopicInMemory(1, "Ẩm thực & Mua sắm", "Từ vựng về đồ ăn, thức uống, giá cả và đi chợ"); // Chủ đề mẫu TOPIK 1 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(10L, "사과", "sa-gwa", "Quả táo / Lời xin lỗi", "Danh từ", 1, "Ẩm thực & Mua sắm", null, // → VocabularyService.addSampleInMemory() dòng 365
                "시장에서 신선한 사과를 샀어요.", "Tôi đã mua những quả táo tươi ở chợ.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(11L, "물", "mul", "Nước", "Danh từ", 1, "Ẩm thực & Mua sắm", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "식당에서 시원한 물을 마셨습니다.", "Tôi đã uống nước mát ở nhà hàng.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(12L, "밥", "bap", "Cơm / Bữa ăn", "Danh từ", 1, "Ẩm thực & Mua sắm", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "점심에 친구와 비빔밥을 먹었어요.", "Bữa trưa tôi đã ăn cơm trộn bibimbap cùng bạn.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(13L, "시장", "si-jang", "Chợ", "Danh từ", 1, "Ẩm thực & Mua sắm", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "주말에 동대문 시장에 구경하러 갔어요.", "Cuối tuần tôi đã đến chợ Dongdaemun để dạo ngắm.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        registerTopicInMemory(1, "Đời sống hàng ngày", "Các hoạt động sinh hoạt, bạn bè và thời gian"); // Chủ đề mẫu TOPIK 1 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(14L, "친구", "chin-gu", "Bạn bè", "Danh từ", 1, "Đời sống hàng ngày", null, // → VocabularyService.addSampleInMemory() dòng 365
                "주말에 오랜만에 친구를 만났습니다.", "Cuối tuần tôi đã gặp bạn cũ sau thời gian dài.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(15L, "일어나다", "il-eo-na-da", "Thức dậy", "Động từ", 1, "Đời sống hàng ngày", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "매일 아침 7시에 일어납니다.", "Mỗi sáng tôi thức dậy lúc 7 giờ.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(16L, "보다", "bo-da", "Xem / Nhìn", "Động từ", 1, "Đời sống hàng ngày", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "저녁에 가족과 함께 텔레비전을 봅니다.", "Buổi tối tôi xem tivi cùng gia đình.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        registerTopicInMemory(1, "Thời tiết & Mùa", "Mùa trong năm, mưa, nắng và nhiệt độ"); // Chủ đề mẫu TOPIK 1 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(17L, "날씨", "nal-ssi", "Thời tiết", "Danh từ", 1, "Thời tiết & Mùa", null, // → VocabularyService.addSampleInMemory() dòng 365
                "오늘 날씨가 정말 맑고 좋아요.", "Hôm nay thời tiết thật trong xanh và đẹp.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(18L, "비", "bi", "Mưa", "Danh từ", 1, "Thời tiết & Mùa", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "밖에 비가 많이 내리고 있어요.", "Bên ngoài trời đang mưa rất to.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(19L, "봄", "bom", "Mùa xuân", "Danh từ", 1, "Thời tiết & Mùa", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "봄에는 꽃이 예쁘게 핍니다.", "Vào mùa xuân hoa nở rất đẹp.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        registerTopicInMemory(1, "Giao thông cơ bản", "Phương tiện đi lại, bến tàu, xe buýt"); // Chủ đề mẫu TOPIK 1 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(20L, "버스", "beo-seu", "Xe buýt", "Danh từ", 1, "Giao thông cơ bản", null, // → VocabularyService.addSampleInMemory() dòng 365
                "학교까지 버스를 타고 다닙니다.", "Tôi đi xe buýt đến trường học.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(21L, "타다", "ta-da", "Đi / Lên (xe, tàu)", "Động từ", 1, "Giao thông cơ bản", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "정류장에서 100번 버스를 타세요.", "Xin hãy lên xe buýt số 100 tại trạm dừng.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(22L, "길", "gil", "Con đường / Đường xá", "Danh từ", 1, "Giao thông cơ bản", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "길을 건널 때는 신호등을 잘 보세요.", "Khi qua đường hãy chú ý nhìn đèn tín hiệu.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        // TOPIK 2
        registerTopicInMemory(2, "Sức khỏe & Y tế", "Bệnh viện, thuốc men và triệu chứng"); // Chủ đề mẫu TOPIK 2 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(23L, "병원", "byeong-won", "Bệnh viện", "Danh từ", 2, "Sức khỏe & Y tế", null, // → VocabularyService.addSampleInMemory() dòng 365
                "감기가 심해서 병원에 가서 진료를 받았습니다.", "Bị cảm nặng nên tôi đã đến bệnh viện khám.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(24L, "약국", "yak-guk", "Hiệu thuốc", "Danh từ", 2, "Sức khỏe & Y tế", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "약국에서 감기약을 사서 먹었어요.", "Tôi đã mua thuốc cảm ở hiệu thuốc và uống.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        registerTopicInMemory(2, "Văn hóa & Sở thích", "Xem phim, âm nhạc, du lịch và giải trí"); // Chủ đề mẫu TOPIK 2 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(25L, "취미", "chwi-mi", "Sở thích", "Danh từ", 2, "Văn hóa & Sở thích", null, // → VocabularyService.addSampleInMemory() dòng 365
                "제 취미는 주말마다 사진을 찍는 것입니다.", "Sở thích của tôi là chụp ảnh vào mỗi cuối tuần.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(26L, "영화관", "yeong-hwa-gwan", "Rạp chiếu phim", "Danh từ", 2, "Văn hóa & Sở thích", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "친구와 함께 영화관에서 한국 영화를 보았습니다.", "Tôi đã xem phim Hàn Quốc cùng bạn ở rạp.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        // TOPIK 3
        registerTopicInMemory(3, "Môi trường & Tự nhiên", "Bảo vệ môi trường, rác thải và khí hậu"); // Chủ đề mẫu TOPIK 3 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(29L, "환경", "hwan-gyeong", "Môi trường", "Danh từ", 3, "Môi trường & Tự nhiên", null, // → VocabularyService.addSampleInMemory() dòng 365
                "환경을 보호하기 위해 일회용품 사용을 줄여야 합니다.", "Để bảo vệ môi trường cần giảm đồ dùng 1 lần.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(30L, "온실효과", "on-sil-hyo-gwa", "Hiệu ứng nhà kính", "Danh từ", 3, "Môi trường & Tự nhiên", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "온실효과로 인해 지구의 평균 기온이 계속 상승하고 있다.", "Do hiệu ứng nhà kính nhiệt độ Trái Đất liên tục tăng.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(31L, "재활용", "jae-hwal-yong", "Tái chế rác thải", "Danh từ", 3, "Môi trường & Tự nhiên", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "분리수거를 철저히 하여 재활용률을 높여야 합니다.", "Cần phân loại rác kỹ để nâng cao tỉ lệ tái chế.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        // TOPIK 4
        registerTopicInMemory(4, "Kinh tế & Xã hội", "Thương mại, thị trường, tiêu dùng"); // Chủ đề mẫu TOPIK 4 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(33L, "경제", "gyeong-je", "Kinh tế", "Danh từ", 4, "Kinh tế & Xã hội", null, // → VocabularyService.addSampleInMemory() dòng 365
                "세계 경제 침체로 인해 수출이 다소 감소했습니다.", "Suy thoái kinh tế khiến xuất khẩu giảm sút.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
        addSampleInMemory(34L, "갈등", "gal-deung", "Mâu thuẫn / Xung đột", "Danh từ", 4, "Kinh tế & Xã hội", null, // constructor addSampleInMemory → VocabularyService.addSampleInMemory() dòng 365
                "대화를 통해 세대 간의 갈등을 해결해야 합니다.", "Cần giải quyết mâu thuẫn thế hệ qua đối thoại.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        // TOPIK 5
        registerTopicInMemory(5, "Khoa học & Xã hội", "Hiện tượng xã hội, công nghệ hiện đại"); // Chủ đề mẫu TOPIK 5 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(37L, "현상", "hyeon-sang", "Hiện tượng", "Danh từ", 5, "Khoa học & Xã hội", null, // → VocabularyService.addSampleInMemory() dòng 365
                "저출산 현상은 국가적 위기로 인식되고 있다.", "Hiện tượng sinh thấp được xem là khủng hoảng quốc gia.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên

        // TOPIK 6
        registerTopicInMemory(6, "Triết học & Tư tưởng", "Tư duy, hệ hình, nhân sinh quan"); // Chủ đề mẫu TOPIK 6 → VocabularyService.registerTopicInMemory() dòng 355
        addSampleInMemory(40L, "패러다임", "pae-reo-da-im", "Hệ hình tư duy (Paradigm)", "Danh từ", 6, "Triết học & Tư tưởng", null, // → VocabularyService.addSampleInMemory() dòng 365
                "생성형 AI 기술의 혁신은 새로운 교육 패러다임을 요구한다.", "Sự đổi mới của AI đòi hỏi hệ hình tư duy mới.", "ACTIVE", now, updated); // tiếp chuỗi của dòng trên
    }

    // Hàm phụ: thêm chủ đề vào topicMap nếu chưa có
    // [Luồng] Gọi từ: VocabularyService.initSampleDataInMemory() dòng 256, 269, 279 …, VocabularyService.addSampleInMemory() dòng 374, VocabularyService.saveOrUpdate() dòng 804, VocabularyService.bulkCreateEntities() dòng 1119
    private void registerTopicInMemory(int level, String name, String desc) {
        String key = topicKey(level, name); // Khóa → VocabularyService.topicKey() dòng 105
        if (!topicMap.containsKey(key)) { // Chưa có
            TopicDTO t = new TopicDTO(topicIdGen.incrementAndGet(), name, level, desc, 0, 0, "ACTIVE"); // Tạo TopicDTO với id tạm
            topicMap.put(key, t); // Ghi vào map
        }
    }

    // Hàm phụ: thêm 1 từ mẫu vào vocabMap (tự sinh phiên âm nếu trống) và đảm bảo có chủ đề
    // [Luồng] Gọi từ: VocabularyService.initSampleDataInMemory() dòng 258, 260, 262 …
    private void addSampleInMemory(Long id, String word, String romanization, String meaning, String wordType,
                                   Integer level, String topic, String audioUrl, String exampleKr, // level = cấp TOPIK; topic = chủ đề; audioUrl = đường dẫn âm thanh; exampleKr = tiếng Hàn ví dụ
                                   String exampleVi, String status, String createdAt, String updatedAt) { // exampleVi = tiếng Việt ví dụ; status = trạng thái; createdAt = lúc tạo; updatedAt = lúc sửa
        if (romanization == null || romanization.trim().isEmpty()) { // Thiếu phiên âm
            romanization = KoreanRomanizer.romanize(word); // Gọi KoreanRomanizer.romanize() dòng 21: tự sinh phiên âm
        }
        VocabularyDTO dto = new VocabularyDTO(id, word, romanization, meaning, wordType, level, topic, // Tạo DTO
                audioUrl, exampleKr, exampleVi, status, createdAt, updatedAt);
        vocabMap.put(id, dto); // Ghi vào map
        registerTopicInMemory(level, topic, "Chủ đề " + topic); // Đảm bảo chủ đề tồn tại → VocabularyService.registerTopicInMemory() dòng 355
    }

    // Tổng hợp số chủ đề, tổng số từ, số từ đang bật và trạng thái cho 6 cấp TOPIK.
    // ==========================================
    // TOPIK LEVEL SUMMARY
    // ==========================================
    // ===== TỔNG QUAN 6 CẤP TOPIK =====
    // Gọi từ ContentVocabularyController (trang chính Kho từ vựng): mỗi cấp hiển thị số chủ đề, số từ, số từ ACTIVE, trạng thái.
    public List<TopikLevelSummaryDTO> getTopikLevelSummaries() {
        List<TopikLevelSummaryDTO> list = new ArrayList<>(); // Danh sách kết quả
        String[] titles = { // Tiêu đề mô tả từng cấp
                "Sơ cấp 1 (Sơ khai)", // tiếp chuỗi của dòng trên
                "Sơ cấp 2 (Giao tiếp cơ bản)", // tiếp chuỗi của dòng trên
                "Trung cấp 1 (Sinh hoạt & Xã hội)", // tiếp chuỗi của dòng trên
                "Trung cấp 2 (Công việc & Chuyên môn)", // tiếp chuỗi của dòng trên
                "Cao cấp 1 (Học thuật & Tranh luận)", // tiếp chuỗi của dòng trên
                "Cao cấp 2 (Lưu loát như người bản xứ)" // tiếp chuỗi của dòng trên
        };

        for (int lvl = 1; lvl <= 6; lvl++) { // Duyệt 6 cấp
            final int l = lvl; // Biến final để dùng trong lambda
            List<TopicDTO> topics = getTopicsByLevel(l); // Gọi getTopicsByLevel() (bên dưới) → VocabularyService.getTopicsByLevel() dòng 420
            long totalWords = vocabMap.values().stream().filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == l).count(); // Đếm từ của cấp
            long activeWords = vocabMap.values().stream().filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == l && "ACTIVE".equalsIgnoreCase(v.getStatus())).count(); // Đếm từ ACTIVE của cấp
            // Cấp 1-2 thuộc TOPIK I, cấp 3-6 thuộc TOPIK II.
            String tier = (l <= 2) ? "TOPIK I" : "TOPIK II"; // Cấp 1-2: TOPIK I, 3-6: TOPIK II
            boolean isLevelActive = levelStatusMap.getOrDefault(l, true); // Cấp đang bật?

            list.add(new TopikLevelSummaryDTO( // Tạo DTO tổng quan
                    l,
                    tier + " · Cấp " + l, // tiếp câu lệnh của dòng trên
                    tier, // tiếp câu lệnh của dòng trên
                    titles[l - 1], // tiếp câu lệnh của dòng trên
                    topics.size(), // gọi topics.size()
                    (int) totalWords, // tiếp câu lệnh của dòng trên
                    (int) activeWords, // tiếp câu lệnh của dòng trên
                    isLevelActive ? "ACTIVE" : "INACTIVE" // tiếp câu lệnh của dòng trên
            ));
        }
        return list; // Trả danh sách
    }

    // Lấy danh sách chủ đề theo cấp TOPIK kèm số lượng từ tổng và từ đang ACTIVE.
    // ==========================================
    // TOPIC MANAGEMENT
    // ==========================================
    // ===== DANH SÁCH CHỦ ĐỀ CỦA 1 CẤP (kèm số từ) =====
    // Gọi từ getTopikLevelSummaries() và ContentVocabularyController.
    public List<TopicDTO> getTopicsByLevel(int level) {
        List<TopicDTO> result = new ArrayList<>(); // Kết quả
        for (TopicDTO t : topicMap.values()) { // Duyệt chủ đề trong bộ nhớ
            if (t.getTopikLevel() != null && t.getTopikLevel() == level) { // Đúng cấp
                long count = vocabMap.values().stream() // Đếm từ thuộc chủ đề
                        .filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == level && t.getName().equalsIgnoreCase(v.getTopic()))
                        .count(); // đếm
                long activeCount = vocabMap.values().stream() // Đếm từ ACTIVE thuộc chủ đề
                        .filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == level && t.getName().equalsIgnoreCase(v.getTopic()) && "ACTIVE".equalsIgnoreCase(v.getStatus()))
                        .count(); // đếm
                t.setWordCount((int) count); // Gán số từ
                t.setActiveCount((int) activeCount); // Gán số từ ACTIVE
                result.add(t); // Thêm vào kết quả
            }
        }
        // Sắp xếp chủ đề tăng dần theo ID để giữ thứ tự hiển thị ổn định.
        result.sort(Comparator.comparing(t -> t.getId() != null ? t.getId() : 0L)); // Sắp theo id (thứ tự tạo)
        return result; // Trả danh sách
    }

    // Lấy thông tin 1 chủ đề theo cấp và tên, đồng thời cập nhật lại số lượng từ hiện có.
    // ===== LẤY 1 CHỦ ĐỀ THEO CẤP + TÊN =====
    // [Luồng] Gọi từ: ContentVocabularyController.deleteVocabulary() dòng 424, 425, ContentVocabularyController.saveVocabulary() dòng 485, 510, 537, ContentVocabularyController.toggleWord() dòng 599, ContentVocabularyController.bulkCreate() dòng 754, 755, ContentVocabularyController.checkDuplicate() dòng 804 …
    public TopicDTO getTopic(int level, String name) {
        TopicDTO t = topicMap.get(topicKey(level, name)); // Tìm trong topicMap → VocabularyService.topicKey() dòng 105
        if (t != null) { // Có
            long count = vocabMap.values().stream() // Đếm số từ
                    .filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == level && t.getName().equalsIgnoreCase(v.getTopic()))
                    .count(); // đếm
            t.setWordCount((int) count); // Gán số từ
        }
        return t; // Trả chủ đề (có thể null)
    }

    // Tạo chủ đề mới trong bộ nhớ + DB, chặn trùng tên trong cùng cấp TOPIK và phát SSE.
    // ===== TẠO CHỦ ĐỀ MỚI =====
    // Gọi từ ContentVocabularyController (form thêm chủ đề trong 1 cấp TOPIK). Trùng tên trong cùng cấp -> lỗi.
    @Transactional
    public TopicDTO createTopic(int level, String name, String description) { // hàm createTopic: tạo chủ đề (trả TopicDTO)
        String cleanName = name.trim(); // Tên đã cắt khoảng trắng
        String key = topicKey(level, cleanName); // Khóa chủ đề → VocabularyService.topicKey() dòng 105
        if (topicMap.containsKey(key)) { // Đã tồn tại
            throw new IllegalArgumentException("Chủ đề \"" + cleanName + "\" đã tồn tại trong TOPIK " + level + "!"); // báo lỗi: Chủ đề \"
        }

        TopicDTO t = new TopicDTO(topicIdGen.incrementAndGet(), cleanName, level, description, 0, 0, "ACTIVE"); // Tạo DTO với id tạm
        topicMap.put(key, t); // Ghi vào bộ nhớ đệm

        // Lưu xuống bảng topics và lấy ID tự tăng từ DB gán ngược lại DTO.
        if (topicRepository != null) { // Có DB
            Topic entity = Topic.builder() // Builder entity chủ đề
                    .level(level)
                    .name(cleanName) // gọi tiếp name()
                    .description(description) // gọi tiếp description()
                    .status("ACTIVE") // gọi tiếp status()
                    .build(); // tạo đối tượng
            Topic saved = topicRepository.save(entity); // Lưu DB
            topicRepository.flush(); // Ghi ngay xuống DB
            t.setId(saved.getId()); // Dùng id thật từ DB
        }

        broadcastChange("TOPIC_CHANGED", Map.of("actionType", "CREATE", "level", level, "name", cleanName)); // Phát sự kiện realtime "TOPIC_CHANGED" → VocabularyService.broadcastChange() dòng 84
        return t; // Trả DTO cho controller
    }

    // Cập nhật tên/mô tả chủ đề -> đồng bộ lại tên chủ đề ở tất cả từ vựng liên quan.
    // ===== ĐỔI TÊN / MÔ TẢ CHỦ ĐỀ =====
    // Gọi từ ContentVocabularyController. Đổi tên chủ đề thì đổi luôn tên chủ đề trên mọi từ vựng thuộc chủ đề đó.
    @Transactional
    public TopicDTO updateTopic(int level, String oldName, String newName, String description) { // hàm updateTopic: cập nhật chủ đề (trả TopicDTO)
        String oldKey = topicKey(level, oldName); // Khóa cũ → VocabularyService.topicKey() dòng 105
        TopicDTO existing = topicMap.get(oldKey); // Chủ đề hiện tại
        if (existing == null) { // Không có
            throw new IllegalArgumentException("Không tìm thấy chủ đề \"" + oldName + "\" trong TOPIK " + level); // báo lỗi: Không tìm thấy chủ đề \"
        }

        String cleanNew = newName.trim(); // Tên mới
        String newKey = topicKey(level, cleanNew); // Khóa mới → VocabularyService.topicKey() dòng 105
        // Không cho phép đổi sang tên đã tồn tại ở chủ đề khác trong cùng cấp.
        if (!oldKey.equals(newKey) && topicMap.containsKey(newKey)) { // Tên mới trùng chủ đề khác
            throw new IllegalArgumentException("Chủ đề \"" + cleanNew + "\" đã tồn tại trong TOPIK " + level + "!"); // báo lỗi: Chủ đề \"
        }

        topicMap.remove(oldKey); // Xóa khóa cũ
        existing.setName(cleanNew); // Đổi tên
        if (description != null) existing.setDescription(description); // Đổi mô tả nếu có
        topicMap.put(newKey, existing); // Ghi lại với khóa mới

        // Cập nhật tên/mô tả chủ đề trong bảng topics.
        if (topicRepository != null) { // Có DB
            topicRepository.findFirstByLevelAndName(level, oldName).ifPresent(entity -> { // Tìm chủ đề trong DB theo cấp + tên cũ → TopicRepository.findFirstByLevelAndName() dòng 29
                entity.setName(cleanNew); // Đổi tên
                if (description != null) entity.setDescription(description); // Đổi mô tả
                topicRepository.save(entity); // Lưu DB
                topicRepository.flush(); // Ghi ngay
            });
        }

        // Cập nhật cột topic của các từ vựng thuộc chủ đề cũ trong DB.
        if (vocabularyRepository != null) { // Có DB từ vựng
            vocabularyRepository.updateTopicName((short) level, oldName, cleanNew); // Gọi VocabularyRepository.updateTopicName() dòng 97: đổi tên chủ đề trên các từ vựng (UPDATE hàng loạt)
        }

        // Đồng bộ tên chủ đề mới cho các từ vựng đang lưu trong vocabMap.
        for (VocabularyDTO v : vocabMap.values()) { // Đồng bộ bộ nhớ đệm
            if (v.getTopikLevel() != null && v.getTopikLevel() == level && oldName.equalsIgnoreCase(v.getTopic())) { // Từ thuộc chủ đề cũ
                v.setTopic(cleanNew); // Gán tên mới
                v.setUpdatedAt(LocalDateTime.now().format(FORMATTER)); // Cập nhật thời gian sửa
            }
        }

        broadcastChange("TOPIC_CHANGED", Map.of("actionType", "UPDATE", "level", level, "oldName", oldName, "name", cleanNew)); // Phát sự kiện realtime → VocabularyService.broadcastChange() dòng 84
        return existing; // Trả chủ đề
    }

    // Xóa chủ đề cùng toàn bộ từ vựng thuộc chủ đề đó (cả DB và bộ nhớ) rồi phát SSE.
    // ===== XÓA CHỦ ĐỀ (kèm toàn bộ từ vựng trong chủ đề) =====
    // Gọi từ ContentVocabularyController. Trả số từ đã xóa để hiển thị thông báo.
    @Transactional
    public int deleteTopic(int level, String name) { // hàm deleteTopic: xóa chủ đề (trả int)
        String key = topicKey(level, name); // Khóa → VocabularyService.topicKey() dòng 105
        topicMap.remove(key); // Xóa khỏi bộ nhớ đệm

        // Xóa bản ghi chủ đề trong bảng topics.
        if (topicRepository != null) { // Có DB
            topicRepository.deleteByLevelAndName(level, name); // Xóa chủ đề trong DB → TopicRepository.deleteByLevelAndName() dòng 39
        }

        // Xóa toàn bộ từ vựng thuộc chủ đề đó trong bảng vocabularies.
        int deletedInDb = 0; // Số từ xóa trong DB
        if (vocabularyRepository != null) { // Có DB từ vựng
            deletedInDb = vocabularyRepository.deleteByLevelAndTopic((short) level, name); // Gọi VocabularyRepository.deleteByLevelAndTopic() dòng 103: xóa các từ của chủ đề
        }

        // Thu thập và xóa các từ tương ứng khỏi vocabMap.
        List<Long> toRemove = new ArrayList<>(); // Id từ cần xóa khỏi bộ nhớ
        for (VocabularyDTO v : vocabMap.values()) { // Duyệt bộ nhớ
            if (v.getTopikLevel() != null && v.getTopikLevel() == level && name.equalsIgnoreCase(v.getTopic())) { // Từ thuộc chủ đề
                toRemove.add(v.getId()); // Ghi nhận id
            }
        }

        for (Long id : toRemove) { // Xóa khỏi vocabMap
            vocabMap.remove(id); // gọi vocabMap.remove()
        }

        int count = Math.max(deletedInDb, toRemove.size()); // Số từ đã xóa
        broadcastChange("TOPIC_CHANGED", Map.of("actionType", "DELETE", "level", level, "name", name, "deletedWords", count)); // Phát sự kiện realtime → VocabularyService.broadcastChange() dòng 84
        return count; // Trả về controller
    }

    // Đếm tổng số từ vựng thuộc 1 chủ đề trong cấp TOPIK tương ứng.
    // ===== ĐẾM SỐ TỪ TRONG 1 CHỦ ĐỀ ===== (ContentVocabularyController dùng để cảnh báo trước khi xóa chủ đề)
    // [Luồng] Gọi từ: VocabularyService.checkTopicAndVocabImportPreview() dòng 1304, ContentVocabularyController.checkTopicDelete() dòng 186
    public int getWordCountInTopic(int level, String name) {
        return (int) vocabMap.values().stream() // Đếm trong bộ nhớ đệm
                .filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == level && name.equalsIgnoreCase(v.getTopic()))
                .count(); // đếm
    }

    // Lấy toàn bộ danh sách từ vựng trong kho (sắp xếp mới nhất lên đầu).
    // ==========================================
    // VOCABULARY CRUD & FILTERS
    // ==========================================
    // ===== TẤT CẢ TỪ VỰNG (mới nhất trước) =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public List<VocabularyDTO> getAll() {
        return vocabMap.values().stream() // Lấy từ bộ nhớ đệm
                .sorted(Comparator.comparing(VocabularyDTO::getId).reversed()) // Sắp id giảm dần
                .collect(Collectors.toList());
    }

    // Tra cứu nhanh 1 từ vựng theo ID trong bộ nhớ đệm.
    // ===== LẤY 1 TỪ THEO ID ===== (ContentVocabularyController xem/sửa từ)
    // [Luồng] Gọi từ: ContentVocabularyController.deleteVocabulary() dòng 408, ContentVocabularyController.getVocabularyDetail() dòng 456, ContentVocabularyController.toggleWord() dòng 589
    public VocabularyDTO getById(Long id) {
        return vocabMap.get(id); // Tra bộ nhớ đệm
    }

    // Tìm 1 từ tiếng Hàn trong bộ nhớ theo cấp TOPIK (không phân biệt hoa/thường).
    // ===== TÌM TỪ TRONG 1 CẤP (bộ nhớ đệm) =====
    // [Luồng] Gọi từ: VocabularyService.existsWordInLevel() dòng 740
    public VocabularyDTO findWordInMap(Integer level, String word) {
        if (word == null || level == null) return null; // Thiếu dữ liệu
        String clean = word.trim(); // Từ sạch
        for (VocabularyDTO v : vocabMap.values()) { // Duyệt bộ nhớ
            if (v.getTopikLevel() != null && v.getTopikLevel().equals(level) // Cùng cấp và cùng từ
                    && v.getWord() != null && v.getWord().trim().equalsIgnoreCase(clean)) {
                return v; // Trả từ tìm thấy
            }
        }
        return null; // Không có
    }

    // ===== TÌM TỪ TRÙNG ===== Tìm từ vựng bị trùng lặp: Trùng 100% tiếng Hàn VÀ cùng loại từ.
    // Dùng để ngăn chặn việc nhập trùng từ vựng mới hoặc sửa thành từ đã có. Gọi từ saveOrUpdate() và ContentVocabularyController (kiểm tra trước).
    // Tham số:
    // excludeId ID bỏ qua (dùng khi chỉnh sửa chính từ vựng đó)
    // word Từ tiếng Hàn cần kiểm tra
    // wordType Loại từ (Danh từ, Động từ, Tính từ, v.v.)
    // Trả về: VocabularyDTO nếu tìm thấy bản ghi trùng, hoặc null nếu không trùng
    public VocabularyDTO findDuplicate(Long excludeId, String word, String wordType) {
        if (word == null || word.trim().isEmpty()) { // Từ trống
            return null; // trả null
        }
        String cleanWord = word.trim().toLowerCase(); // Từ viết thường
        String cleanPos = (wordType != null && !wordType.trim().isEmpty()) ? wordType.trim().toLowerCase() : "danh từ"; // Loại từ viết thường (mặc định "danh từ")

        // 1. Kiểm tra trong bộ nhớ (vocabMap)
        for (VocabularyDTO v : vocabMap.values()) { // Duyệt bộ nhớ
            if (excludeId != null && v.getId() != null && v.getId().equals(excludeId)) { // Bỏ qua chính từ đang sửa
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            String vWord = v.getWord() != null ? v.getWord().trim().toLowerCase() : ""; // Từ của bản ghi
            String vPos = (v.getWordType() != null && !v.getWordType().trim().isEmpty()) ? v.getWordType().trim().toLowerCase() : "danh từ"; // Loại từ của bản ghi
            if (vWord.equals(cleanWord) && vPos.equals(cleanPos)) { // Trùng cả từ và loại từ
                return v; // Trả bản ghi trùng
            }
        }

        // 2. Kiểm tra trong Database (vocabularyRepository) nếu có
        if (vocabularyRepository != null) { // Có DB
            try { // bắt lỗi cho khối lệnh bên dưới
                String searchPos = (wordType != null && !wordType.trim().isEmpty()) ? wordType.trim() : "Danh từ"; // Loại từ để truy vấn
                List<Vocabulary> matches = vocabularyRepository.findDuplicates(word.trim(), searchPos); // Gọi VocabularyRepository.findDuplicates() dòng 28
                for (Vocabulary entity : matches) { // Duyệt kết quả
                    if (excludeId != null && entity.getId().equals(excludeId)) { // Bỏ qua chính từ đang sửa
                        continue; // bỏ qua, xét phần tử tiếp theo
                    }
                    VocabularyDTO inMap = vocabMap.get(entity.getId()); // Ưu tiên bản trong bộ nhớ
                    if (inMap != null) { // nếu inMap có giá trị
                        return inMap; // trả inMap
                    }
                    return new VocabularyDTO( // Chuyển entity -> DTO
                            entity.getId(), entity.getWord(), entity.getRomanization(), entity.getMeaningVi(),
                            entity.getPos(), entity.getLevel() != null ? entity.getLevel().intValue() : 1, // gọi entity.getPos()
                            entity.getTopic(), entity.getAudioUrl(), entity.getExampleKr(), entity.getExampleVi(), // gọi entity.getTopic()
                            entity.getStatus(), null, null // tiếp câu lệnh của dòng trên
                    );
                }
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Ignore DB query errors in standalone/test environments
            }
        }

        return null; // Không trùng
    }

    // Trả true nếu có từ trùng (bọc findDuplicate)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public boolean existsDuplicate(Long excludeId, String word, String wordType) {
        return findDuplicate(excludeId, word, wordType) != null; // trả findDuplicate(excludeId, word, wordType) != null → VocabularyService.findDuplicate() dòng 608
    }

    // ===== KIỂM TRA TRÙNG KHI NHẬP EXCEL ===== Chỉ các từ đang ACTIVE và còn gắn với
    // chủ đề hợp lệ mới thuộc dữ liệu hiện hành của hệ thống.
    // [Luồng] Gọi từ: VocabularyService.bulkCreateEntities() dòng 1107
    private boolean existsActiveImportDuplicate(String word, String wordType) {
        return findActiveImportDuplicate(word, wordType) != null; // trả findActiveImportDuplicate(word, wordType) != null → VocabularyService.findActiveImportDuplicate() dòng 669
    }

    // Tìm từ trùng đang hiệu lực (ACTIVE, có chủ đề, cấp và chủ đề đang bật). Gọi từ ContentVocabularyController và các hàm import.
    public VocabularyDTO findActiveImportDuplicate(String word, String wordType) {
        if (word == null || word.trim().isEmpty()) { // Từ trống
            return null; // trả null
        }
        String cleanWord = word.trim().toLowerCase(); // Từ viết thường
        String cleanPos = (wordType != null && !wordType.trim().isEmpty()) // Loại từ viết thường
                ? wordType.trim().toLowerCase() : "danh từ";

        for (VocabularyDTO v : vocabMap.values()) { // Duyệt bộ nhớ
            if (v.getStatus() != null && !v.getStatus().trim().isEmpty() // Bỏ từ không ACTIVE hoặc không có chủ đề
                    && !"ACTIVE".equalsIgnoreCase(v.getStatus())
                    || v.getTopic() == null || v.getTopic().trim().isEmpty()) { // tiếp biểu thức của dòng trên
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            if (v.getTopikLevel() != null && !isLevelActive(v.getTopikLevel())) { // Bỏ từ thuộc cấp đang tắt → VocabularyService.isLevelActive() dòng 1623
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            TopicDTO currentTopic = v.getTopikLevel() == null ? null // Chủ đề hiện tại của từ
                    : topicMap.get(topicKey(v.getTopikLevel(), v.getTopic())); // → VocabularyService.topicKey() dòng 105
            if (currentTopic != null && !currentTopic.isActive()) { // Bỏ từ thuộc chủ đề đang tắt
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            String vWord = v.getWord() != null ? v.getWord().trim().toLowerCase() : ""; // Từ của bản ghi
            String vPos = (v.getWordType() != null && !v.getWordType().trim().isEmpty()) // Loại từ của bản ghi
                    ? v.getWordType().trim().toLowerCase() : "danh từ";
            if (vWord.equals(cleanWord) && vPos.equals(cleanPos)) { // Trùng
                return v; // Trả bản ghi
            }
        }

        if (vocabularyRepository != null) { // Có DB
            try { // bắt lỗi cho khối lệnh bên dưới
                String searchPos = (wordType != null && !wordType.trim().isEmpty()) // Loại từ để truy vấn
                        ? wordType.trim() : "Danh từ";
                List<Vocabulary> matches = vocabularyRepository.findDuplicates(word.trim(), searchPos); // Tìm trùng trong DB → VocabularyRepository.findDuplicates() dòng 28
                for (Vocabulary entity : matches) { // Duyệt kết quả
                    if ((entity.getStatus() == null || entity.getStatus().trim().isEmpty() // ACTIVE (hoặc chưa có trạng thái) và có chủ đề
                            || "ACTIVE".equalsIgnoreCase(entity.getStatus()))
                            && entity.getTopic() != null && !entity.getTopic().trim().isEmpty()) { // tiếp biểu thức của dòng trên
                        int entityLevel = entity.getLevel() != null ? entity.getLevel().intValue() : 1; // Cấp
                        TopicDTO currentTopic = topicMap.get(topicKey(entityLevel, entity.getTopic())); // Chủ đề trong bộ nhớ → VocabularyService.topicKey() dòng 105
                        if (!isLevelActive(entityLevel) || currentTopic == null || !currentTopic.isActive()) { // Cấp tắt / chủ đề không có / chủ đề tắt -> bỏ qua → VocabularyService.isLevelActive() dòng 1623
                            continue; // bỏ qua, xét phần tử tiếp theo
                        }
                        VocabularyDTO inMap = vocabMap.get(entity.getId()); // Ưu tiên bản trong bộ nhớ
                        if (inMap != null) return inMap; // nếu inMap có giá trị -> dừng, trả kết quả
                        return new VocabularyDTO( // Chuyển entity -> DTO
                                entity.getId(), entity.getWord(), entity.getRomanization(), entity.getMeaningVi(),
                                entity.getPos(), entity.getLevel() != null ? entity.getLevel().intValue() : 1, // gọi entity.getPos()
                                entity.getTopic(), entity.getAudioUrl(), entity.getExampleKr(), entity.getExampleVi(), // gọi entity.getTopic()
                                entity.getStatus(), null, null // tiếp câu lệnh của dòng trên
                        );
                    }
                }
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Ignore DB query errors in standalone/test environments
            }
        }
        return null; // Không trùng
    }

    // ===== TỪ ĐÃ CÓ TRONG CẤP? =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public boolean existsWordInLevel(Integer level, String word) {
        if (level == null || word == null || word.trim().isEmpty()) { // Thiếu dữ liệu
            return false; // trả false
        }
        String clean = word.trim(); // Từ sạch
        if (vocabularyRepository != null) { // Có DB
            return vocabularyRepository.existsByLevelAndWord(level.shortValue(), clean); // Gọi VocabularyRepository.existsByLevelAndWord() dòng 46
        }
        return findWordInMap(level, clean) != null; // Không có DB -> tìm trong bộ nhớ → VocabularyService.findWordInMap() dòng 589
    }

    // ===== TỪ VỰNG CỦA 1 CHỦ ĐỀ =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public List<VocabularyDTO> getByLevelAndTopic(int level, String topic) {
        return vocabMap.values().stream() // Lọc bộ nhớ đệm
                .filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == level && topic.equalsIgnoreCase(v.getTopic())) // Đúng cấp và chủ đề
                .sorted(Comparator.comparing(VocabularyDTO::getId).reversed()) // Mới nhất trước
                .collect(Collectors.toList());
    }

    // Tìm kiếm và lọc từ vựng theo từ khóa (Hàn/Romanization/Nghĩa), cấp TOPIK, chủ đề, loại từ và trạng thái.
    // ===== TÌM KIẾM + LỌC TỪ VỰNG =====
    // Gọi từ ContentVocabularyController: query (từ/phiên âm/nghĩa), level, topic, wordType, status ("ALL" hoặc trống = không lọc).
    public List<VocabularyDTO> searchAndFilter(String query, Integer level, String topic, String wordType, String status) {
        return vocabMap.values().stream() // Lọc bộ nhớ đệm
                .filter(v -> {
                    // Khớp từ khóa trên cả tiếng Hàn, phiên âm và nghĩa tiếng Việt.
                    if (query != null && !query.trim().isEmpty()) { // Có từ khóa
                        String q = query.trim().toLowerCase(); // Từ khóa viết thường
                        boolean matchWord = v.getWord() != null && v.getWord().toLowerCase().contains(q); // Khớp từ tiếng Hàn
                        boolean matchRom = v.getRomanization() != null && v.getRomanization().toLowerCase().contains(q); // Khớp phiên âm
                        boolean matchMean = v.getMeaning() != null && v.getMeaning().toLowerCase().contains(q); // Khớp nghĩa
                        if (!matchWord && !matchRom && !matchMean) { // Không khớp gì -> loại
                            return false; // trả false
                        }
                    }
                    // Lọc theo cấp độ TOPIK (1..6).
                    if (level != null && level > 0) { // Lọc theo cấp
                        if (v.getTopikLevel() == null || !v.getTopikLevel().equals(level)) { // nếu v.getTopikLevel() chưa có hoặc !v.getTopikLevel().equals(level)
                            return false; // trả false
                        }
                    }
                    // Lọc theo tên chủ đề (bỏ qua nếu chọn ALL).
                    if (topic != null && !topic.trim().isEmpty() && !topic.equalsIgnoreCase("ALL")) { // Lọc theo chủ đề
                        if (v.getTopic() == null || !v.getTopic().equalsIgnoreCase(topic.trim())) {
                            return false; // trả false
                        }
                    }
                    // Lọc theo loại từ (Danh từ, Động từ, ...).
                    if (wordType != null && !wordType.trim().isEmpty() && !wordType.equalsIgnoreCase("ALL")) { // Lọc theo loại từ
                        if (v.getWordType() == null || !v.getWordType().equalsIgnoreCase(wordType.trim())) {
                            return false; // trả false
                        }
                    }
                    // Lọc theo trạng thái ACTIVE / INACTIVE.
                    if (status != null && !status.trim().isEmpty() && !status.equalsIgnoreCase("ALL")) { // Lọc theo trạng thái
                        if (v.getStatus() == null || !v.getStatus().equalsIgnoreCase(status.trim())) {
                            return false; // trả false
                        }
                    }
                    return true; // Qua hết bộ lọc
                })
                // Mới nhất (ID lớn nhất) hiển thị lên đầu danh sách quản lý.
                .sorted(Comparator.comparing(VocabularyDTO::getId).reversed()) // Mới nhất trước
                .collect(Collectors.toList());
    }

    // ===== THÊM / SỬA TỪ VỰNG ===== CONTENT MANAGER TẠO HOẶC SỬA TỪ VỰNG:
    // Dữ liệu được chuyển trực tiếp vào Database! Gọi từ ContentVocabularyController (form từ vựng).
    @Transactional
    public VocabularyDTO saveOrUpdate(VocabularyDTO dto) { // hàm saveOrUpdate: lưu Or cập nhật (trả VocabularyDTO)
        String now = LocalDateTime.now().format(FORMATTER); // Thời điểm hiện tại dạng chuỗi
        if (dto.getRomanization() == null || dto.getRomanization().trim().isEmpty()) { // Thiếu phiên âm
            dto.setRomanization(KoreanRomanizer.romanize(dto.getWord())); // Tự sinh bằng KoreanRomanizer → KoreanRomanizer.romanize() dòng 21
        }

        // Đảm bảo chủ đề tồn tại trong cả bộ nhớ và DB trước khi lưu từ vựng.
        if (dto.getTopikLevel() != null && dto.getTopic() != null && !dto.getTopic().trim().isEmpty()) { // Có cấp và chủ đề
            String topicName = dto.getTopic().trim(); // Tên chủ đề
            registerTopicInMemory(dto.getTopikLevel(), topicName, "Chủ đề " + topicName); // Đảm bảo có trong bộ nhớ → VocabularyService.registerTopicInMemory() dòng 355
            if (topicRepository != null && !topicRepository.existsByLevelAndName(dto.getTopikLevel(), topicName)) { // Chưa có trong DB → TopicRepository.existsByLevelAndName() dòng 32
                Topic newTopic = Topic.builder() // Tạo chủ đề mới ACTIVE
                        .level(dto.getTopikLevel())
                        .name(topicName) // gọi tiếp name()
                        .description("Chủ đề " + topicName) // gọi tiếp description()
                        .status("ACTIVE") // gọi tiếp status()
                        .build(); // tạo đối tượng
                topicRepository.save(newTopic); // Lưu DB
            }
        }

        Vocabulary entity = null; // Entity cần lưu
        VocabularyDTO existingInMap = null; // Bản ghi trong bộ nhớ

        // Nếu có ID -> tìm bản ghi hiện có trong DB và vocabMap để cập nhật.
        if (dto.getId() != null && dto.getId() > 0) { // Đang sửa (có id)
            if (vocabularyRepository != null) { // nếu vocabularyRepository có giá trị
                entity = vocabularyRepository.findById(dto.getId()).orElse(null); // Lấy entity từ DB
            }
            existingInMap = vocabMap.get(dto.getId()); // Lấy bản trong bộ nhớ
        }

        // KIỂM TRA TRÙNG LẶP:
        // Khi nhập từ vựng mới (hoặc chỉnh sửa), nếu từ nào trùng 100% tiếng Hàn và cùng loại từ
        // thì sẽ báo là đã tồn tại và không cho nhập!
        boolean isNew = (dto.getId() == null || dto.getId() <= 0); // Thêm mới khi không có id
        VocabularyDTO duplicate = findDuplicate(dto.getId(), dto.getWord(), dto.getWordType()); // Gọi findDuplicate() (ở trên) → VocabularyService.findDuplicate() dòng 608
        if (duplicate != null) { // Trùng -> báo lỗi
            String cleanPos = (dto.getWordType() != null && !dto.getWordType().trim().isEmpty()) ? dto.getWordType().trim() : "Danh từ"; // Loại từ hiển thị
            String action = isNew ? "thêm mới" : "cập nhật"; // Hành động hiển thị
            throw new IllegalArgumentException("Từ vựng \"" + (dto.getWord() != null ? dto.getWord().trim() : "") 
                    + "\" với loại từ \"" + cleanPos // tiếp biểu thức của dòng trên
                    + "\" đã tồn tại trong hệ thống (TOPIK Cấp " + duplicate.getTopikLevel() // tiếp biểu thức của dòng trên
                    + " · Chủ đề " + duplicate.getTopic() + ")! Không thể " + action + " từ trùng lặp."); // tiếp biểu thức của dòng trên
        }

        if (isNew) { // nếu isNew
            // Thêm mới vào Database
            entity = Vocabulary.builder() // Builder entity mới
                    .word(dto.getWord() != null ? dto.getWord().trim() : "")
                    .romanization(dto.getRomanization() != null ? dto.getRomanization().trim() : "") // gọi tiếp romanization()
                    .pos(dto.getWordType() != null ? dto.getWordType().trim() : "Danh từ") // gọi tiếp pos()
                    .meaningVi(dto.getMeaning() != null ? dto.getMeaning().trim() : "") // gọi tiếp meaningVi()
                    .level(dto.getTopikLevel() != null ? dto.getTopikLevel().shortValue() : 1) // gọi tiếp level()
                    .topic(dto.getTopic() != null ? dto.getTopic().trim() : "") // gọi tiếp topic()
                    .audioUrl(dto.getAudioUrl()) // gọi tiếp audioUrl()
                    .exampleKr(dto.getExampleKr()) // gọi tiếp exampleKr()
                    .exampleVi(dto.getExampleVi()) // gọi tiếp exampleVi()
                    .status(dto.getStatus() != null && !dto.getStatus().trim().isEmpty() ? dto.getStatus().trim().toUpperCase() : "ACTIVE") // Trạng thái gửi lên hoặc ACTIVE
                    .topicId(1) // topic_id mặc định 1 (chủ đề lưu theo tên ở cột topic)
                    .build();

            if (vocabularyRepository != null) { // Có DB
                entity = vocabularyRepository.save(entity); // Lưu DB
                vocabularyRepository.flush(); // Ghi ngay
                dto.setId(entity.getId()); // Lấy id thật
            } else { // trường hợp còn lại
                dto.setId(vocabIdGen.incrementAndGet()); // Không có DB -> id tạm
            }

            dto.setCreatedAt(now); // Ngày tạo
            dto.setUpdatedAt(now); // Ngày sửa
            dto.setTopikLevelName(VocabularyDTO.formatTopikName(dto.getTopikLevel())); // Tên cấp hiển thị → VocabularyDTO.formatTopikName() dòng 52
            vocabMap.put(dto.getId(), dto); // Ghi bộ nhớ đệm
            // Broadcast VOCAB_SAVED (CREATE)
            broadcastChange("VOCAB_SAVED", Map.of( // Phát sự kiện realtime "VOCAB_SAVED" → VocabularyService.broadcastChange() dòng 84
                    "id", dto.getId(),
                    "word", dto.getWord() != null ? dto.getWord() : "", // tiếp chuỗi của dòng trên
                    "level", dto.getTopikLevel() != null ? dto.getTopikLevel() : 0, // tiếp chuỗi của dòng trên
                    "topic", dto.getTopic() != null ? dto.getTopic() : "", // tiếp chuỗi của dòng trên
                    "status", dto.getStatus() != null ? dto.getStatus() : "ACTIVE" // tiếp chuỗi của dòng trên
            ));
            return dto; // Trả DTO cho controller
        } else { // trường hợp còn lại
            // Cập nhật từ vựng trong Database
            if (entity != null && vocabularyRepository != null) { // Có entity trong DB
                entity.setWord(dto.getWord() != null ? dto.getWord().trim() : entity.getWord()); // Cập nhật từ
                entity.setRomanization(dto.getRomanization() != null ? dto.getRomanization().trim() : entity.getRomanization()); // Phiên âm
                entity.setPos(dto.getWordType()); // Loại từ
                entity.setMeaningVi(dto.getMeaning()); // Nghĩa
                if (dto.getTopikLevel() != null) { // Có cấp
                    entity.setLevel(dto.getTopikLevel().shortValue()); // Gán cấp
                }
                if (dto.getTopic() != null) { // nếu dto.getTopic() có giá trị
                    entity.setTopic(dto.getTopic().trim()); // Gán chủ đề
                }
                entity.setAudioUrl(dto.getAudioUrl()); // Âm thanh
                entity.setExampleKr(dto.getExampleKr()); // Ví dụ tiếng Hàn
                entity.setExampleVi(dto.getExampleVi()); // Ví dụ tiếng Việt
                if (dto.getStatus() != null && !dto.getStatus().trim().isEmpty()) { // Có trạng thái
                    entity.setStatus(dto.getStatus().trim().toUpperCase()); // Gán trạng thái viết hoa
                }
                vocabularyRepository.save(entity); // Lưu DB
                vocabularyRepository.flush(); // Ghi ngay
            }

            VocabularyDTO result; // Kết quả trả về
            if (existingInMap != null) { // Có bản trong bộ nhớ -> cập nhật các trường
                existingInMap.setWord(dto.getWord() != null ? dto.getWord().trim() : existingInMap.getWord()); // Từ
                existingInMap.setRomanization(dto.getRomanization()); // Phiên âm
                existingInMap.setMeaning(dto.getMeaning()); // Nghĩa
                existingInMap.setWordType(dto.getWordType()); // Loại từ
                existingInMap.setTopikLevel(dto.getTopikLevel()); // Cấp
                existingInMap.setTopikLevelName(VocabularyDTO.formatTopikName(dto.getTopikLevel())); // Tên cấp hiển thị → VocabularyDTO.formatTopikName() dòng 52
                existingInMap.setTopic(dto.getTopic()); // Chủ đề
                existingInMap.setAudioUrl(dto.getAudioUrl()); // Âm thanh
                existingInMap.setExampleKr(dto.getExampleKr()); // Ví dụ Hàn
                existingInMap.setExampleVi(dto.getExampleVi()); // Ví dụ Việt
                if (dto.getStatus() != null && !dto.getStatus().trim().isEmpty()) { // Có trạng thái
                    existingInMap.setStatus(dto.getStatus()); // Gán trạng thái
                }
                existingInMap.setUpdatedAt(now); // Thời gian sửa
                result = existingInMap; // Kết quả
            } else { // Chưa có trong bộ nhớ
                dto.setUpdatedAt(now); // Thời gian sửa
                dto.setTopikLevelName(VocabularyDTO.formatTopikName(dto.getTopikLevel())); // Tên cấp → VocabularyDTO.formatTopikName() dòng 52
                vocabMap.put(dto.getId(), dto); // Ghi vào bộ nhớ
                result = dto; // Kết quả
            }
            // Broadcast VOCAB_SAVED (UPDATE)
            broadcastChange("VOCAB_SAVED", Map.of( // Phát sự kiện realtime → VocabularyService.broadcastChange() dòng 84
                    "id", result.getId() != null ? result.getId() : 0L,
                    "word", result.getWord() != null ? result.getWord() : "", // tiếp chuỗi của dòng trên
                    "level", result.getTopikLevel() != null ? result.getTopikLevel() : 0, // tiếp chuỗi của dòng trên
                    "topic", result.getTopic() != null ? result.getTopic() : "", // tiếp chuỗi của dòng trên
                    "status", result.getStatus() != null ? result.getStatus() : "ACTIVE" // tiếp chuỗi của dòng trên
            ));
            return result; // Trả DTO cho controller
        }
    }

    // Đảo trạng thái ACTIVE <-> INACTIVE của 1 từ vựng (bộ nhớ + DB) và phát SSE.
    // ===== BẬT/TẮT 1 TỪ VỰNG (ACTIVE <-> INACTIVE) =====
    // Gọi từ ContentVocabularyController.
    @Transactional
    public boolean toggleWordStatus(Long id) { // hàm toggleWordStatus: bật/tắt từ trạng thái (trả boolean)
        VocabularyDTO v = vocabMap.get(id); // Lấy từ trong bộ nhớ
        if (v != null) { // Có
            String newStatus = "ACTIVE".equalsIgnoreCase(v.getStatus()) ? "INACTIVE" : "ACTIVE"; // Trạng thái mới (đảo ngược)
            v.setStatus(newStatus); // Gán trạng thái
            v.setUpdatedAt(LocalDateTime.now().format(FORMATTER)); // Thời gian sửa

            // Cập nhật trạng thái xuống DB nếu có repository.
            if (vocabularyRepository != null) { // Có DB
                vocabularyRepository.findById(id).ifPresent(entity -> { // Tìm entity
                    entity.setStatus(newStatus); // Gán trạng thái
                    vocabularyRepository.save(entity); // Lưu DB
                });
            }
            broadcastChange("VOCAB_TOGGLED", Map.of( // Phát sự kiện realtime "VOCAB_TOGGLED" → VocabularyService.broadcastChange() dòng 84
                    "id", id,
                    "status", newStatus, // tiếp chuỗi của dòng trên
                    "level", v.getTopikLevel() != null ? v.getTopikLevel() : 0, // tiếp chuỗi của dòng trên
                    "topic", v.getTopic() != null ? v.getTopic() : "", // tiếp chuỗi của dòng trên
                    "word", v.getWord() != null ? v.getWord() : "" // tiếp chuỗi của dòng trên
            ));
            return true; // Thành công
        }
        return false; // Không tìm thấy
    }

    // Bật/tắt toàn bộ chủ đề cùng tên trên tất cả 6 cấp TOPIK.
    // ===== BẬT/TẮT 1 CHỦ ĐỀ Ở MỌI CẤP (theo tên) =====
    // [Luồng] Gọi từ: ContentVocabularyController.bulkToggle() dòng 686
    @Transactional
    public int toggleTopicStatus(String topic, boolean active) { // hàm toggleTopicStatus: bật/tắt chủ đề trạng thái (trả int)
        if (topic == null || topic.trim().isEmpty()) return 0; // Tên trống
        int count = 0; // Tổng số từ bị ảnh hưởng
        for (int l = 1; l <= 6; l++) { // Duyệt 6 cấp
            count += toggleTopicStatus(l, topic, active); // Gọi bản theo cấp bên dưới → VocabularyService.toggleTopicStatus() dòng 978
        }
        return count; // Trả tổng
    }

    // Bật/tắt 1 chủ đề theo cấp TOPIK -> đồng bộ trạng thái cho toàn bộ từ vựng trong chủ đề đó.
    // ===== BẬT/TẮT 1 CHỦ ĐỀ TRONG 1 CẤP (kèm mọi từ trong chủ đề) =====
    // Gọi từ ContentVocabularyController/ContentPortalController (công tắc chủ đề). Trả số từ bị ảnh hưởng.
    @Transactional
    public int toggleTopicStatus(int level, String topic, boolean active) { // hàm toggleTopicStatus: bật/tắt chủ đề trạng thái (trả int)
        if (topic == null || topic.trim().isEmpty()) return 0; // Tên trống
        String newStatus = active ? "ACTIVE" : "INACTIVE"; // Trạng thái mới
        String now = LocalDateTime.now().format(FORMATTER); // Thời điểm

        // Cập nhật trạng thái chủ đề trong topicMap.
        TopicDTO t = topicMap.get(topicKey(level, topic)); // Chủ đề trong bộ nhớ → VocabularyService.topicKey() dòng 105
        if (t != null) { // Có
            t.setStatus(newStatus); // Gán trạng thái
        }

        // Cập nhật trạng thái chủ đề trong bảng topics.
        if (topicRepository != null) { // Có DB chủ đề
            try { // bắt lỗi cho khối lệnh bên dưới
                topicRepository.findFirstByLevelAndName(level, topic).ifPresent(entity -> { // Tìm chủ đề trong DB → TopicRepository.findFirstByLevelAndName() dòng 29
                    entity.setStatus(newStatus); // Gán trạng thái
                    topicRepository.save(entity); // Lưu
                    topicRepository.flush(); // Ghi ngay
                });
            } catch (Exception ex) { // Lỗi DB
                log.warn("Lỗi cập nhật topic trong database: {}", ex.getMessage()); // Ghi log
            }
        }

        // Cập nhật hàng loạt trạng thái các từ vựng thuộc chủ đề trong DB.
        if (vocabularyRepository != null) { // Có DB từ vựng
            try { // bắt lỗi cho khối lệnh bên dưới
                List<Vocabulary> entities = vocabularyRepository.findByLevelAndTopic((short) level, topic); // Gọi VocabularyRepository.findByLevelAndTopic() dòng 55: các từ của chủ đề
                entities.forEach(entity -> entity.setStatus(newStatus)); // Gán trạng thái cho từng từ
                if (!entities.isEmpty()) vocabularyRepository.saveAllAndFlush(entities); // Lưu hàng loạt
            } catch (Exception ex) { // Lỗi DB
                log.warn("Lỗi cập nhật trạng thái từ vựng trong database: {}", ex.getMessage()); // Ghi log
            }
        }

        // Đồng bộ lại trạng thái trong vocabMap và đếm số từ bị ảnh hưởng.
        int count = 0; // Đếm từ bị ảnh hưởng
        for (VocabularyDTO v : vocabMap.values()) { // Đồng bộ bộ nhớ
            if (v.getTopikLevel() != null && v.getTopikLevel() == level && topic.equalsIgnoreCase(v.getTopic())) { // Từ thuộc chủ đề
                v.setStatus(newStatus); // Gán trạng thái
                v.setUpdatedAt(now); // Thời gian sửa
                count++; // Tăng đếm
            }
        }
        broadcastChange("TOPIC_TOGGLED", Map.of( // Phát sự kiện realtime "TOPIC_TOGGLED" → VocabularyService.broadcastChange() dòng 84
                "level", level,
                "topic", topic, // tiếp chuỗi của dòng trên
                "active", active, // tiếp chuỗi của dòng trên
                "affectedCount", count // tiếp chuỗi của dòng trên
        ));
        return count; // Trả số từ
    }

    // Bật/tắt toàn bộ cấp TOPIK (cập nhật levelStatusMap, mọi topic và mọi từ vựng của cấp đó).
    // ===== BẬT/TẮT CẢ 1 CẤP TOPIK (mọi chủ đề + mọi từ trong cấp) =====
    // Gọi từ ContentVocabularyController (công tắc cấp TOPIK). Trả số từ bị ảnh hưởng.
    @Transactional
    public int toggleTopikLevelStatus(int level, boolean active) { // hàm toggleTopikLevelStatus: bật/tắt Topik cấp trạng thái (trả int)
        String newStatus = active ? "ACTIVE" : "INACTIVE"; // Trạng thái mới
        levelStatusMap.put(level, active); // Ghi trạng thái cấp
        String now = LocalDateTime.now().format(FORMATTER); // Thời điểm

        // Cập nhật trạng thái tất cả chủ đề thuộc cấp TOPIK này (bộ nhớ + DB).
        for (TopicDTO t : topicMap.values()) { // Duyệt chủ đề
            if (t.getTopikLevel() != null && t.getTopikLevel() == level) { // Thuộc cấp
                t.setStatus(newStatus); // Gán trạng thái chủ đề
                if (topicRepository != null) { // Có DB
                    try { // bắt lỗi cho khối lệnh bên dưới
                        topicRepository.findFirstByLevelAndName(level, t.getName()).ifPresent(entity -> { // Tìm chủ đề trong DB → TopicRepository.findFirstByLevelAndName() dòng 29
                            entity.setStatus(newStatus); // Gán trạng thái
                            topicRepository.save(entity); // Lưu
                            topicRepository.flush(); // Ghi ngay
                        });
                    } catch (Exception ignored) {} // Bỏ qua lỗi
                }
            }
        }

        // Cập nhật hàng loạt trạng thái các từ vựng thuộc cấp TOPIK này trong DB.
        if (vocabularyRepository != null) { // Có DB từ vựng
            try { // bắt lỗi cho khối lệnh bên dưới
                List<Vocabulary> entities = vocabularyRepository.findByLevel((short) level); // Gọi VocabularyRepository.findByLevel() dòng 49: mọi từ của cấp
                entities.forEach(entity -> entity.setStatus(newStatus)); // Gán trạng thái
                if (!entities.isEmpty()) vocabularyRepository.saveAllAndFlush(entities); // Lưu hàng loạt
            } catch (Exception ex) { // Lỗi DB
                log.warn("Lỗi cập nhật cấp độ từ vựng trong database: {}", ex.getMessage()); // Ghi log
            }
        }

        // Đồng bộ trạng thái vào vocabMap và đếm số từ đã cập nhật.
        int count = 0; // Đếm từ bị ảnh hưởng
        for (VocabularyDTO v : vocabMap.values()) { // Đồng bộ bộ nhớ
            if (v.getTopikLevel() != null && v.getTopikLevel() == level) { // Thuộc cấp
                v.setStatus(newStatus); // Gán trạng thái
                v.setUpdatedAt(now); // Thời gian sửa
                count++; // Tăng đếm
            }
        }
        broadcastChange("LEVEL_TOGGLED", Map.of( // Phát sự kiện realtime "LEVEL_TOGGLED" → VocabularyService.broadcastChange() dòng 84
                "level", level,
                "active", active, // tiếp chuỗi của dòng trên
                "affectedCount", count // tiếp chuỗi của dòng trên
        ));
        return count; // Trả số từ
    }

    // ===== NHẬP HÀNG LOẠT TỪ VỰNG ===== Nhập hàng loạt từ vựng (Bulk import Excel):
    // Tự động chống trùng lặp:
    // 1. Nếu trong file Excel có các từ bị trùng 100% tiếng Hàn & loại từ -> chỉ lấy từ đầu tiên, tự động loại bỏ các từ xuất hiện sau.
    // 2. Nếu từ đã tồn tại trong CSDL/hệ thống (trùng 100% tiếng Hàn & loại từ) -> tự động bỏ qua, chỉ giữ lại đúng 1 từ duy nhất đã có!
    // Gọi từ ContentVocabularyController (import Excel theo chủ đề) và importTopicsAndVocabularies().
    @Transactional
    public List<VocabularyDTO> bulkCreateEntities(List<VocabularyDTO> list) { // hàm bulkCreateEntities: bulk tạo Entities (trả List<VocabularyDTO>)
        if (list == null || list.isEmpty()) return Collections.emptyList(); // Danh sách rỗng
        String now = LocalDateTime.now().format(FORMATTER); // Thời điểm

        // Tập hợp để lọc các từ bị lặp lại trong chính file Excel (chỉ giữ từ đầu tiên)
        Set<String> seenInBatch = new HashSet<>(); // Khóa "từ_loại từ" đã gặp trong đợt import
        List<Vocabulary> entitiesToSave = new ArrayList<>(); // Entity cần lưu
        List<VocabularyDTO> dtoListToSave = new ArrayList<>(); // DTO tương ứng (cùng thứ tự)

        for (VocabularyDTO item : list) { // Duyệt từng dòng
            if (item.getWord() == null || item.getWord().trim().isEmpty()) { // Bỏ dòng thiếu từ
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            String cleanWord = item.getWord().trim(); // Từ sạch
            String cleanPos = (item.getWordType() != null && !item.getWordType().trim().isEmpty()) ? item.getWordType().trim() : "Danh từ"; // Loại từ (mặc định Danh từ)
            int lvl = item.getTopikLevel() != null ? item.getTopikLevel() : 1; // Cấp (mặc định 1)
            String key = cleanWord.toLowerCase() + "_" + cleanPos.toLowerCase(); // Khóa chống trùng

            // 1. Nếu từ này bị trùng trong cùng đợt import (xuất hiện ở dòng sau) -> Bỏ qua
            if (seenInBatch.contains(key)) {
                continue; // bỏ qua, xét phần tử tiếp theo
            }
            seenInBatch.add(key); // Đánh dấu đã gặp

            // 2. Nếu từ này đã tồn tại trong CSDL hoặc trong hệ thống -> Bỏ qua, chỉ giữ 1 từ đã tồn tại
            if (existsActiveImportDuplicate(cleanWord, cleanPos)) { // Hàm phụ existsActiveImportDuplicate() → VocabularyService.existsActiveImportDuplicate() dòng 664
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            if (item.getRomanization() == null || item.getRomanization().trim().isEmpty()) { // Thiếu phiên âm
                item.setRomanization(KoreanRomanizer.romanize(cleanWord)); // Tự sinh phiên âm → KoreanRomanizer.romanize() dòng 21
            }

            String status = (item.getStatus() != null && !item.getStatus().trim().isEmpty()) ? item.getStatus() : "ACTIVE"; // Trạng thái (mặc định ACTIVE)
            String topicName = item.getTopic() != null ? item.getTopic().trim() : "Chung"; // Chủ đề (mặc định "Chung")

            // Đảm bảo topic tồn tại
            registerTopicInMemory(lvl, topicName, "Chủ đề " + topicName); // Đảm bảo chủ đề trong bộ nhớ → VocabularyService.registerTopicInMemory() dòng 355
            if (topicRepository != null && !topicRepository.existsByLevelAndName(lvl, topicName)) { // Chưa có trong DB → TopicRepository.existsByLevelAndName() dòng 32
                Topic newTopic = Topic.builder() // Tạo chủ đề mới
                        .level(lvl)
                        .name(topicName) // gọi tiếp name()
                        .description("Chủ đề " + topicName) // gọi tiếp description()
                        .status("ACTIVE") // gọi tiếp status()
                        .build(); // tạo đối tượng
                topicRepository.save(newTopic); // Lưu DB
            }

            Vocabulary entity = Vocabulary.builder() // Builder entity từ vựng
                    .word(cleanWord)
                    .romanization(item.getRomanization().trim()) // gọi tiếp romanization()
                    .pos(cleanPos) // gọi tiếp pos()
                    .meaningVi(item.getMeaning() != null ? item.getMeaning().trim() : "") // gọi tiếp meaningVi()
                    .level((short) lvl) // gọi tiếp level()
                    .topic(topicName) // gọi tiếp topic()
                    .audioUrl(item.getAudioUrl()) // gọi tiếp audioUrl()
                    .exampleKr(item.getExampleKr()) // gọi tiếp exampleKr()
                    .exampleVi(item.getExampleVi()) // gọi tiếp exampleVi()
                    .status(status) // gọi tiếp status()
                    .topicId(1) // gọi tiếp topicId()
                    .build(); // tạo đối tượng

            entitiesToSave.add(entity); // Thêm vào danh sách lưu
            dtoListToSave.add(item); // Thêm DTO tương ứng
        }

        List<VocabularyDTO> resultList = new ArrayList<>(); // Kết quả
        if (vocabularyRepository != null && !entitiesToSave.isEmpty()) { // Có DB và có dữ liệu
            List<Vocabulary> saved = vocabularyRepository.saveAllAndFlush(entitiesToSave); // Lưu hàng loạt
            for (int i = 0; i < saved.size(); i++) { // Duyệt kết quả lưu
                Vocabulary s = saved.get(i); // Entity đã lưu
                VocabularyDTO d = dtoListToSave.get(i); // DTO tương ứng
                d.setId(s.getId()); // Gán id thật
                d.setCreatedAt(now); // Ngày tạo
                d.setUpdatedAt(now); // Ngày sửa
                d.setStatus(s.getStatus()); // Trạng thái
                d.setTopikLevelName(VocabularyDTO.formatTopikName(d.getTopikLevel())); // Tên cấp → VocabularyDTO.formatTopikName() dòng 52
                vocabMap.put(s.getId(), d); // Ghi bộ nhớ
                resultList.add(d); // Thêm vào kết quả
            }
        } else { // Không có DB
            for (VocabularyDTO item : dtoListToSave) { // Duyệt
                long newId = vocabIdGen.incrementAndGet(); // Id tạm
                item.setId(newId); // gọi item.setId()
                item.setCreatedAt(now); // gọi item.setCreatedAt()
                item.setUpdatedAt(now); // gọi item.setUpdatedAt()
                item.setTopikLevelName(VocabularyDTO.formatTopikName(item.getTopikLevel())); // gọi item.setTopikLevelName() → VocabularyDTO.formatTopikName() dòng 52
                vocabMap.put(newId, item); // Ghi bộ nhớ
                resultList.add(item); // Thêm vào kết quả
            }
        }

        broadcastChange("BULK_CREATED", Map.of("count", resultList.size(), "items", resultList)); // Phát sự kiện realtime "BULK_CREATED" → VocabularyService.broadcastChange() dòng 84
        return resultList; // Trả danh sách đã tạo
    }

    // ===== TÌM CHỦ ĐỀ CHUẨN (không phân biệt hoa thường) =====
    // Trả chủ đề đã có trong cấp (ưu tiên bộ nhớ, sau đó DB), null nếu chưa có. Dùng khi import để gộp vào chủ đề cũ.
    // [Luồng] Gọi từ: VocabularyService.checkTopicAndVocabImportPreview() dòng 1290, VocabularyService.importTopicsAndVocabularies() dòng 1417, 1437, 1469
    public TopicDTO resolveCanonicalTopic(int level, String name) {
        if (name == null || name.trim().isEmpty()) return null; // Tên trống
        String clean = name.trim(); // Tên sạch
        TopicDTO inMem = topicMap.get(topicKey(level, clean)); // Tìm trong bộ nhớ → VocabularyService.topicKey() dòng 105
        if (inMem != null) return inMem; // Có -> trả
        if (topicRepository != null) { // Có DB
            for (Topic entity : topicRepository.findByLevel(level)) { // Gọi TopicRepository.findByLevel() dòng 20: duyệt chủ đề của cấp
                if (entity.getName() != null && entity.getName().trim().equalsIgnoreCase(clean)) { // So tên không phân biệt hoa thường
                    TopicDTO dto = new TopicDTO(entity.getId(), entity.getName().trim(), level, // Chuyển DTO
                            entity.getDescription(), 0, 0, entity.getStatus() != null ? entity.getStatus() : "ACTIVE");
                    topicMap.put(topicKey(level, dto.getName()), dto); // Ghi vào bộ nhớ → VocabularyService.topicKey() dòng 105
                    return dto; // Trả chủ đề
                }
            }
        }
        return null; // Không có
    }

    // Hàm phụ: kiểm tra từ đã tồn tại trong đúng chủ đề & cấp TOPIK mục tiêu hay chưa (bất kể ACTIVE/INACTIVE).
    // [Luồng] Gọi từ: VocabularyService.checkTopicAndVocabImportPreview() dòng 1324, VocabularyService.importTopicsAndVocabularies() dòng 1453
    private VocabularyDTO findWordInTargetTopic(int level, String topicName, String word, String wordType) {
        if (word == null || word.trim().isEmpty() || topicName == null || topicName.trim().isEmpty()) return null; // Thiếu dữ liệu
        String cleanWord = word.trim().toLowerCase(); // Từ viết thường
        String cleanPos = (wordType != null && !wordType.trim().isEmpty()) ? wordType.trim().toLowerCase() : "danh từ"; // Loại từ viết thường
        String cleanTopic = topicName.trim(); // Chủ đề sạch

        for (VocabularyDTO v : vocabMap.values()) { // Duyệt bộ nhớ
            if (v.getTopikLevel() == null || v.getTopikLevel() != level || v.getTopic() == null) continue; // Khác cấp / không có chủ đề -> bỏ
            if (!v.getTopic().trim().equalsIgnoreCase(cleanTopic)) continue; // Khác chủ đề -> bỏ
            String vWord = v.getWord() != null ? v.getWord().trim().toLowerCase() : ""; // Từ của bản ghi
            String vPos = (v.getWordType() != null && !v.getWordType().trim().isEmpty()) ? v.getWordType().trim().toLowerCase() : "danh từ"; // Loại từ của bản ghi
            if (vWord.equals(cleanWord) && vPos.equals(cleanPos)) { // Trùng
                return v; // Trả bản ghi
            }
        }
        if (vocabularyRepository != null) { // Có DB
            try { // bắt lỗi cho khối lệnh bên dưới
                String searchPos = (wordType != null && !wordType.trim().isEmpty()) ? wordType.trim() : "Danh từ"; // Loại từ để truy vấn
                for (Vocabulary entity : vocabularyRepository.findDuplicates(word.trim(), searchPos)) { // Tìm trùng trong DB → VocabularyRepository.findDuplicates() dòng 28
                    int entityLevel = entity.getLevel() != null ? entity.getLevel().intValue() : 1; // Cấp của entity
                    if (entityLevel == level && entity.getTopic() != null && entity.getTopic().trim().equalsIgnoreCase(cleanTopic)) { // Cùng cấp và cùng chủ đề
                        return vocabMap.getOrDefault(entity.getId(), new VocabularyDTO( // Trả bản trong bộ nhớ hoặc chuyển entity -> DTO
                                entity.getId(), entity.getWord(), entity.getRomanization(), entity.getMeaningVi(),
                                entity.getPos(), entityLevel, entity.getTopic(), entity.getAudioUrl(), // gọi entity.getPos()
                                entity.getExampleKr(), entity.getExampleVi(), entity.getStatus(), null, null)); // gọi entity.getExampleKr()
                    }
                }
            } catch (Exception ignored) {} // Bỏ qua lỗi DB
        }
        return null; // Không có
    }

    // Hàm phụ: đọc cấp TOPIK (số hoặc chuỗi "TOPIK 3") -> 1..6, sai trả -1
    // [Luồng] Gọi từ: VocabularyService.checkTopicAndVocabImportPreview() dòng 1273
    private static int parseTopikLevel(Object raw) {
        if (raw == null) return -1; // Null
        if (raw instanceof Number n) { // Là số
            int val = n.intValue(); // Giá trị
            return (val >= 1 && val <= 6) ? val : -1; // Hợp lệ 1..6
        }
        String digits = raw.toString().replaceAll("\\D", ""); // Chỉ giữ chữ số
        if (digits.isEmpty()) return -1; // Không có số
        try { // bắt lỗi cho khối lệnh bên dưới
            int val = Integer.parseInt(digits); // Đổi sang số
            return (val >= 1 && val <= 6) ? val : -1; // Hợp lệ 1..6
        } catch (NumberFormatException e) { // Lỗi
            return -1; // trả -1
        }
    }

    // ===== XEM TRƯỚC IMPORT CHỦ ĐỀ & TỪ VỰNG (TOPIK 1–6) ===== Phân tích trước file Excel nhập cả Chủ đề & Từ vựng theo TOPIK 1–6:
    // - Kiểm tra cấp độ TOPIK (1..6) và tên chủ đề;
    // - Phân loại chủ đề mới vs chủ đề đã tồn tại trong cấp độ đó (để báo cáo & chờ Quản lý xác nhận);
    // - Phân loại từ hợp lệ vs từ đã có trong chủ đề đó / trùng lặp hệ thống (không import).
    // items: các dòng do trình duyệt đọc từ Excel gửi lên (index, word, meaning, wordType, topikLevel, topic). Gọi từ ContentVocabularyController.
    public Map<String, Object> checkTopicAndVocabImportPreview(List<Map<String, Object>> items) {
        if (items == null || items.isEmpty()) { // Không có dòng -> trả kết quả rỗng
            return Map.of("rows", List.of(), "topics", List.of(), "hasExistingTopics", false, // trả Map.of("rows", List.of(), "topics", List.of(), "h…
                    "existingTopicCount", 0, "newTopicCount", 0, "validCount", 0, "duplicateCount", 0, "errorCount", 0); // tiếp chuỗi của dòng trên
        }

        List<Map<String, Object>> rowReports = new ArrayList<>(); // Báo cáo từng dòng
        Map<String, Map<String, Object>> topicSummaries = new LinkedHashMap<>(); // Tổng kết theo chủ đề
        Set<String> seenInBatch = new HashSet<>(); // Khóa đã gặp trong file
        int validCount = 0, duplicateCount = 0, errorCount = 0; // Bộ đếm

        for (Map<String, Object> item : items) { // Duyệt từng dòng
            int index = item.get("index") instanceof Number n ? n.intValue() : -1; // Số thứ tự dòng
            String word = item.get("word") != null ? item.get("word").toString().trim() : ""; // Từ
            String meaning = item.get("meaning") != null ? item.get("meaning").toString().trim() : ""; // Nghĩa
            String wordType = item.get("wordType") != null && !item.get("wordType").toString().trim().isEmpty() // Loại từ (mặc định Danh từ)
                    ? item.get("wordType").toString().trim() : "Danh từ";
            int level = parseTopikLevel(item.get("topikLevel")); // Cấp TOPIK → VocabularyService.parseTopikLevel() dòng 1235
            String rawTopic = item.get("topic") != null ? item.get("topic").toString().trim() : ""; // Tên chủ đề thô

            String rowStatus; // Trạng thái dòng: VALID / DUPLICATE / ERROR
            String message; // Thông báo
            boolean topicExists = false; // Chủ đề đã có?
            String canonicalTopic = rawTopic; // Tên chủ đề chuẩn

            if (level < 1 || level > 6) { // Cấp sai
                rowStatus = "ERROR"; // cập nhật rowStatus
                message = "Cấp TOPIK phải từ 1 đến 6"; // cập nhật message
                errorCount++; // cập nhật errorCount
            } else if (rawTopic.isEmpty()) { // Thiếu chủ đề
                rowStatus = "ERROR"; // cập nhật rowStatus
                message = "Thiếu tên chủ đề"; // cập nhật message
                errorCount++; // cập nhật errorCount
            } else { // Dữ liệu cấp/chủ đề hợp lệ
                TopicDTO existingTopic = resolveCanonicalTopic(level, rawTopic); // Tìm chủ đề đã có → VocabularyService.resolveCanonicalTopic() dòng 1181
                topicExists = existingTopic != null; // Đã có?
                final String resolvedTopicName = existingTopic != null ? existingTopic.getName() : rawTopic; // Dùng tên chuẩn nếu đã có
                canonicalTopic = resolvedTopicName; // Ghi lại

                String tKey = topicKey(level, resolvedTopicName); // Khóa chủ đề → VocabularyService.topicKey() dòng 105
                Map<String, Object> tSum = topicSummaries.computeIfAbsent(tKey, k -> { // Lấy hoặc tạo bản tổng kết của chủ đề
                    Map<String, Object> m = new LinkedHashMap<>(); // m = tạo mới LinkedHashMap<>
                    m.put("key", k); // Khóa chủ đề
                    m.put("topikLevel", level); // Cấp
                    m.put("topikLevelName", VocabularyDTO.formatTopikName(level)); // Tên cấp hiển thị → VocabularyDTO.formatTopikName() dòng 52
                    m.put("topicName", rawTopic); // Tên trong file
                    m.put("canonicalTopicName", resolvedTopicName); // Tên chuẩn
                    m.put("existsInSystem", existingTopic != null); // Đã có trong hệ thống?
                    m.put("existingWordCount", existingTopic != null ? getWordCountInTopic(level, existingTopic.getName()) : 0); // Số từ hiện có trong chủ đề → VocabularyService.getWordCountInTopic() dòng 564
                    m.put("validWordsCount", 0); // Số từ hợp lệ
                    m.put("duplicateWordsCount", 0); // Số từ trùng
                    m.put("errorWordsCount", 0); // Số từ lỗi
                    m.put("duplicateWords", new ArrayList<String>()); // Danh sách từ trùng
                    return m;
                });

                if (word.isEmpty()) { // Thiếu từ
                    rowStatus = "ERROR"; // cập nhật rowStatus
                    message = "Thiếu từ tiếng Hàn"; // cập nhật message
                    errorCount++; // cập nhật errorCount
                    tSum.put("errorWordsCount", (Integer) tSum.get("errorWordsCount") + 1); // Tăng lỗi cho chủ đề
                } else if (meaning.isEmpty()) { // Thiếu nghĩa
                    rowStatus = "ERROR"; // cập nhật rowStatus
                    message = "Thiếu nghĩa tiếng Việt"; // cập nhật message
                    errorCount++; // cập nhật errorCount
                    tSum.put("errorWordsCount", (Integer) tSum.get("errorWordsCount") + 1); // Tăng lỗi cho chủ đề
                } else {
                    String batchKey = word.toLowerCase() + "_" + wordType.toLowerCase(); // Khóa chống trùng trong file
                    VocabularyDTO dupInTopic = findWordInTargetTopic(level, canonicalTopic, word, wordType); // Hàm phụ findWordInTargetTopic(): đã có trong chủ đề đích? → VocabularyService.findWordInTargetTopic() dòng 1201
                    VocabularyDTO dupInSystem = dupInTopic == null ? findActiveImportDuplicate(word, wordType) : null; // Nếu chưa -> kiểm tra trùng toàn hệ thống → VocabularyService.findActiveImportDuplicate() dòng 669

                    if (!seenInBatch.add(batchKey)) { // Trùng dòng trước trong file
                        rowStatus = "DUPLICATE_BATCH"; // cập nhật rowStatus
                        message = "Trùng lặp với dòng trước trong file Excel (Không import)"; // cập nhật message
                        duplicateCount++; // cập nhật duplicateCount
                        tSum.put("duplicateWordsCount", (Integer) tSum.get("duplicateWordsCount") + 1); // ghi khoá "duplicateWordsCount" vào tSum
                    } else if (dupInTopic != null) { // Đã có trong chủ đề
                        rowStatus = "DUPLICATE_IN_TOPIC"; // cập nhật rowStatus
                        message = "Đã có trong chủ đề \"" + canonicalTopic + "\" (TOPIK " + level + ") — Không import"; // cập nhật message
                        duplicateCount++; // cập nhật duplicateCount
                        tSum.put("duplicateWordsCount", (Integer) tSum.get("duplicateWordsCount") + 1); // ghi khoá "duplicateWordsCount" vào tSum
                        @SuppressWarnings("unchecked") // Bỏ cảnh báo ép kiểu
                        List<String> dw = (List<String>) tSum.get("duplicateWords"); // Danh sách từ trùng của chủ đề
                        dw.add(word + " (" + wordType + ")"); // Thêm từ trùng
                    } else if (dupInSystem != null) { // Trùng ở chủ đề khác trong hệ thống
                        rowStatus = "DUPLICATE_SYSTEM"; // cập nhật rowStatus
                        message = "Đã có trong hệ thống (TOPIK " + dupInSystem.getTopikLevel() + " · Chủ đề \"" + dupInSystem.getTopic() + "\") — Không import"; // cập nhật message
                        duplicateCount++; // cập nhật duplicateCount
                        tSum.put("duplicateWordsCount", (Integer) tSum.get("duplicateWordsCount") + 1); // ghi khoá "duplicateWordsCount" vào tSum
                        @SuppressWarnings("unchecked") // tắt cảnh báo trình biên dịch
                        List<String> dw = (List<String>) tSum.get("duplicateWords"); // Danh sách từ trùng
                        dw.add(word + " (" + wordType + ")"); // Thêm từ trùng
                    } else { // Hợp lệ
                        rowStatus = "VALID"; // cập nhật rowStatus
                        message = topicExists // Thông báo: thêm vào chủ đề cũ hay tạo chủ đề mới
                                ? "Hợp lệ — sẽ thêm vào chủ đề có sẵn \"" + canonicalTopic + "\""
                                : "Hợp lệ — sẽ tạo chủ đề mới \"" + canonicalTopic + "\""; // tiếp biểu thức của dòng trên
                        validCount++; // Tăng hợp lệ
                        tSum.put("validWordsCount", (Integer) tSum.get("validWordsCount") + 1); // Tăng hợp lệ cho chủ đề
                    }
                }
            }

            Map<String, Object> row = new LinkedHashMap<>(); // Báo cáo dòng
            row.put("index", index); // Số dòng
            row.put("word", word); // Từ
            row.put("topikLevel", level); // Cấp
            row.put("topic", canonicalTopic); // Chủ đề chuẩn
            row.put("topicExists", topicExists); // Chủ đề đã có?
            row.put("status", rowStatus); // Trạng thái dòng
            row.put("message", message); // Thông báo
            rowReports.add(row); // Thêm vào danh sách
        }

        List<Map<String, Object>> topics = new ArrayList<>(topicSummaries.values()); // Danh sách tổng kết chủ đề
        long existingTopicCount = topics.stream().filter(t -> Boolean.TRUE.equals(t.get("existsInSystem"))).count(); // Số chủ đề đã có
        long newTopicCount = topics.size() - existingTopicCount; // Số chủ đề mới

        Map<String, Object> out = new LinkedHashMap<>(); // Kết quả JSON trả về controller
        out.put("rows", rowReports); // ghi khoá "rows" vào out
        out.put("topics", topics); // ghi khoá "topics" vào out
        out.put("hasExistingTopics", existingTopicCount > 0); // ghi khoá "hasExistingTopics" vào out
        out.put("existingTopicCount", (int) existingTopicCount); // ghi khoá "existingTopicCount" vào out
        out.put("newTopicCount", (int) newTopicCount); // ghi khoá "newTopicCount" vào out
        out.put("validCount", validCount); // ghi khoá "validCount" vào out
        out.put("duplicateCount", duplicateCount); // ghi khoá "duplicateCount" vào out
        out.put("errorCount", errorCount); // ghi khoá "errorCount" vào out
        return out; // Trả kết quả
    }

    // ===== IMPORT CHỦ ĐỀ & TỪ VỰNG (TOPIK 1–6) ===== Import đồng thời Chủ đề mới & Từ vựng từ Excel cho Kho từ vựng TOPIK 1–6:
    // - Chủ đề chưa có -> tạo chủ đề mới luôn.
    // - Chủ đề đã có ở cấp TOPIK tương ứng -> bắt buộc đã được Quản lý xác nhận (hoặc chọn bỏ qua), tuyệt đối gộp vào chủ đề cũ, không tạo trùng chủ đề.
    // - Từ vựng đã có trong chủ đề / hệ thống -> bỏ qua và báo cáo chi tiết những từ không được import.
    // Gọi từ ContentVocabularyController (nút "Xác nhận import"). topicDescriptions: khóa chủ đề -> mô tả nhập trong file.
    @Transactional // Cả lần import trong 1 transaction
    public Map<String, Object> importTopicsAndVocabularies(List<VocabularyDTO> list,
                                                            Map<String, String> topicDescriptions, // topicDescriptions = chủ đề Descriptions
                                                            boolean confirmMergeExisting, // confirmMergeExisting = xác nhận Merge Existing
                                                            boolean skipExistingTopics) { // skipExistingTopics = skip Existing Topics
        if (list == null || list.isEmpty()) { // Danh sách trống
            throw new IllegalArgumentException("Danh sách từ vựng cần import đang trống."); // báo lỗi: Danh sách từ vựng cần import đang trống.
        }

        String now = LocalDateTime.now().format(FORMATTER); // Thời điểm
        Set<String> seenInBatch = new HashSet<>(); // Khóa từ đã gặp
        List<Vocabulary> entitiesToSave = new ArrayList<>(); // Entity cần lưu
        List<VocabularyDTO> dtoListToSave = new ArrayList<>(); // DTO tương ứng
        List<Map<String, Object>> skippedWords = new ArrayList<>(); // Từ bị bỏ qua (kèm lý do)
        Set<String> createdTopics = new LinkedHashSet<>(); // Chủ đề mới tạo
        Set<String> mergedTopics = new LinkedHashSet<>(); // Chủ đề được gộp
        List<String> pendingExistingTopics = new ArrayList<>(); // Chủ đề đã có xuất hiện trong file

        for (VocabularyDTO item : list) { // Vòng 1: kiểm tra dữ liệu và tìm chủ đề đã có
            if (item == null || item.getWord() == null || item.getWord().trim().isEmpty()) continue; // Bỏ dòng thiếu từ
            if (item.getTopikLevel() == null || item.getTopikLevel() < 1 || item.getTopikLevel() > 6) { // Cấp sai -> dừng
                throw new IllegalArgumentException("Cấp TOPIK không hợp lệ cho từ \"" + item.getWord() + "\" (phải từ 1 đến 6)."); // báo lỗi: Cấp TOPIK không hợp lệ cho từ \"
            }
            if (item.getTopic() == null || item.getTopic().trim().isEmpty()) { // Thiếu chủ đề -> dừng
                throw new IllegalArgumentException("Thiếu tên chủ đề cho từ \"" + item.getWord() + "\"."); // báo lỗi: Thiếu tên chủ đề cho từ \"
            }
            TopicDTO existingTopic = resolveCanonicalTopic(item.getTopikLevel(), item.getTopic()); // Tìm chủ đề đã có → VocabularyService.resolveCanonicalTopic() dòng 1181
            if (existingTopic != null) { // Có
                String label = "TOPIK " + item.getTopikLevel() + " · " + existingTopic.getName(); // Nhãn hiển thị
                if (!pendingExistingTopics.contains(label)) pendingExistingTopics.add(label); // Ghi nhận (không lặp)
            }
        }

        if (!pendingExistingTopics.isEmpty() && !confirmMergeExisting && !skipExistingTopics) { // Có chủ đề đã tồn tại mà chưa chọn gộp/bỏ qua -> yêu cầu xác nhận
            throw new IllegalArgumentException("Phát hiện chủ đề đã có trong hệ thống (" // báo lỗi: Phát hiện chủ đề đã có trong hệ thống (
                    + String.join(", ", pendingExistingTopics) // tiếp biểu thức của dòng trên
                    + "). Vui lòng xác nhận gộp vào chủ đề đã có hoặc chọn bỏ qua chủ đề trùng."); // tiếp biểu thức của dòng trên
        }

        for (VocabularyDTO item : list) { // Vòng 2: xử lý lưu từng từ
            if (item == null || item.getWord() == null || item.getWord().trim().isEmpty()) continue; // Bỏ dòng thiếu từ
            String cleanWord = item.getWord().trim(); // Từ sạch
            String cleanPos = (item.getWordType() != null && !item.getWordType().trim().isEmpty()) // Loại từ
                    ? item.getWordType().trim() : "Danh từ";
            int lvl = item.getTopikLevel(); // Cấp
            String rawTopic = item.getTopic().trim(); // Chủ đề thô
            TopicDTO existingTopic = resolveCanonicalTopic(lvl, rawTopic); // Chủ đề đã có → VocabularyService.resolveCanonicalTopic() dòng 1181
            String canonicalTopic = existingTopic != null ? existingTopic.getName() : rawTopic; // Tên chủ đề chuẩn

            if (existingTopic != null && skipExistingTopics) { // Người dùng chọn bỏ qua chủ đề đã có
                skippedWords.add(Map.of("word", cleanWord, "wordType", cleanPos, "topikLevel", lvl, // Ghi lý do bỏ qua
                        "topic", canonicalTopic, "reason", "Bỏ qua chủ đề đã tồn tại"));
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            String batchKey = cleanWord.toLowerCase() + "_" + cleanPos.toLowerCase(); // Khóa chống trùng
            if (!seenInBatch.add(batchKey)) { // Trùng trong file
                skippedWords.add(Map.of("word", cleanWord, "wordType", cleanPos, "topikLevel", lvl, // Ghi lý do
                        "topic", canonicalTopic, "reason", "Trùng lặp trong file Excel"));
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            VocabularyDTO dupInTopic = findWordInTargetTopic(lvl, canonicalTopic, cleanWord, cleanPos); // Đã có trong chủ đề đích → VocabularyService.findWordInTargetTopic() dòng 1201
            if (dupInTopic != null) { // Có
                skippedWords.add(Map.of("word", cleanWord, "wordType", cleanPos, "topikLevel", lvl, // Ghi lý do
                        "topic", canonicalTopic, "reason", "Đã có trong chủ đề \"" + canonicalTopic + "\""));
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            VocabularyDTO dupSystem = findActiveImportDuplicate(cleanWord, cleanPos); // Trùng trong hệ thống → VocabularyService.findActiveImportDuplicate() dòng 669
            if (dupSystem != null) { // Có
                skippedWords.add(Map.of("word", cleanWord, "wordType", cleanPos, "topikLevel", lvl, // Ghi lý do
                        "topic", canonicalTopic, "reason", "Đã có trong TOPIK " + dupSystem.getTopikLevel() + " · " + dupSystem.getTopic()));
                continue; // bỏ qua, xét phần tử tiếp theo
            }

            // Tạo chủ đề mới nếu chưa tồn tại; nếu đã có thì giữ nguyên chủ đề cũ (không tạo mới)
            String tKey = topicKey(lvl, canonicalTopic); // Khóa chủ đề → VocabularyService.topicKey() dòng 105
            if (existingTopic == null && resolveCanonicalTopic(lvl, canonicalTopic) == null) { // Chủ đề chưa có (kể cả chưa được tạo ở dòng trước) → VocabularyService.resolveCanonicalTopic() dòng 1181
                String customDesc = topicDescriptions != null ? topicDescriptions.get(tKey) : null; // Mô tả trong file
                String desc = (customDesc != null && !customDesc.trim().isEmpty()) ? customDesc.trim() : ("Chủ đề " + canonicalTopic); // Mô tả (mặc định "Chủ đề ...")
                createTopic(lvl, canonicalTopic, desc); // Gọi createTopic() (ở trên) → VocabularyService.createTopic() dòng 455
                createdTopics.add("TOPIK " + lvl + " · " + canonicalTopic); // Ghi nhận chủ đề mới
            } else {
                mergedTopics.add("TOPIK " + lvl + " · " + canonicalTopic); // Ghi nhận chủ đề gộp
            }

            if (item.getRomanization() == null || item.getRomanization().trim().isEmpty()) { // Thiếu phiên âm
                item.setRomanization(KoreanRomanizer.romanize(cleanWord)); // Tự sinh phiên âm → KoreanRomanizer.romanize() dòng 21
            }
            String status = (item.getStatus() != null && !item.getStatus().trim().isEmpty()) ? item.getStatus() : "ACTIVE"; // Trạng thái (mặc định ACTIVE)
            item.setTopic(canonicalTopic); // Dùng tên chủ đề chuẩn

            Vocabulary entity = Vocabulary.builder() // Builder entity từ vựng
                    .word(cleanWord)
                    .romanization(item.getRomanization().trim()) // gọi tiếp romanization()
                    .pos(cleanPos) // gọi tiếp pos()
                    .meaningVi(item.getMeaning() != null ? item.getMeaning().trim() : "") // gọi tiếp meaningVi()
                    .level((short) lvl) // gọi tiếp level()
                    .topic(canonicalTopic) // gọi tiếp topic()
                    .audioUrl(item.getAudioUrl()) // gọi tiếp audioUrl()
                    .exampleKr(item.getExampleKr()) // gọi tiếp exampleKr()
                    .exampleVi(item.getExampleVi()) // gọi tiếp exampleVi()
                    .status(status) // gọi tiếp status()
                    .topicId(1) // gọi tiếp topicId()
                    .build(); // tạo đối tượng

            entitiesToSave.add(entity); // Thêm vào danh sách lưu
            dtoListToSave.add(item); // DTO tương ứng
        }

        List<VocabularyDTO> resultList = persistBatchEntities(entitiesToSave, dtoListToSave, now); // Hàm phụ persistBatchEntities(): lưu DB + cập nhật bộ nhớ → VocabularyService.persistBatchEntities() dòng 1520
        broadcastChange("BULK_CREATED", Map.of("count", resultList.size(), "items", resultList)); // Phát sự kiện realtime → VocabularyService.broadcastChange() dòng 84

        Map<String, Object> out = new LinkedHashMap<>(); // Kết quả JSON
        out.put("success", true); // Thành công
        out.put("importedWordsCount", resultList.size()); // Số từ đã import
        out.put("createdTopicsCount", createdTopics.size()); // Số chủ đề mới
        out.put("mergedTopicsCount", mergedTopics.size()); // Số chủ đề gộp
        out.put("skippedDuplicateCount", skippedWords.size()); // Số từ bỏ qua
        out.put("createdTopics", new ArrayList<>(createdTopics)); // Danh sách chủ đề mới
        out.put("mergedTopics", new ArrayList<>(mergedTopics)); // Danh sách chủ đề gộp
        out.put("skippedWords", skippedWords); // Danh sách từ bỏ qua
        out.put("data", resultList); // Dữ liệu đã import
        return out; // Trả về controller
    }

    // Hàm phụ: lưu hàng loạt entity xuống DB, gán id thật cho DTO và ghi vào bộ nhớ đệm (không có DB thì dùng id tạm)
    // [Luồng] Gọi từ: VocabularyService.importTopicsAndVocabularies() dòng 1502
    private List<VocabularyDTO> persistBatchEntities(List<Vocabulary> entitiesToSave, List<VocabularyDTO> dtoListToSave, String now) {
        List<VocabularyDTO> resultList = new ArrayList<>(); // Kết quả
        if (vocabularyRepository != null && !entitiesToSave.isEmpty()) { // Có DB và có dữ liệu
            List<Vocabulary> saved = vocabularyRepository.saveAllAndFlush(entitiesToSave); // Lưu hàng loạt
            for (int i = 0; i < saved.size(); i++) { // Duyệt kết quả
                Vocabulary s = saved.get(i); // Entity đã lưu
                VocabularyDTO d = dtoListToSave.get(i); // DTO tương ứng
                d.setId(s.getId()); // Id thật
                d.setCreatedAt(now); // Ngày tạo
                d.setUpdatedAt(now); // Ngày sửa
                d.setStatus(s.getStatus()); // Trạng thái
                d.setTopikLevelName(VocabularyDTO.formatTopikName(d.getTopikLevel())); // Tên cấp → VocabularyDTO.formatTopikName() dòng 52
                vocabMap.put(s.getId(), d); // Ghi bộ nhớ
                resultList.add(d); // Thêm vào kết quả
            }
        } else { // Không có DB
            for (VocabularyDTO item : dtoListToSave) { // duyệt từng item trong dtoListToSave
                long newId = vocabIdGen.incrementAndGet(); // Id tạm
                item.setId(newId); // gọi item.setId()
                item.setCreatedAt(now); // gọi item.setCreatedAt()
                item.setUpdatedAt(now); // gọi item.setUpdatedAt()
                item.setTopikLevelName(VocabularyDTO.formatTopikName(item.getTopikLevel())); // gọi item.setTopikLevelName() → VocabularyDTO.formatTopikName() dòng 52
                vocabMap.put(newId, item); // Ghi bộ nhớ
                resultList.add(item); // Thêm vào kết quả
            }
        }
        return resultList; // Trả danh sách
    }

    // Nhập hàng loạt, trả số từ đã tạo (bọc bulkCreateEntities)
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    @Transactional
    public int bulkCreate(List<VocabularyDTO> list) { // hàm bulkCreate: bulk tạo (trả int)
        return bulkCreateEntities(list).size(); // trả bulkCreateEntities(list).size() → VocabularyService.bulkCreateEntities() dòng 1082
    }

    // ===== XÓA TỪ VỰNG ===== Xóa từ vựng theo ID — xóa khỏi vocabMap và DB, sau đó broadcast sự kiện VOCAB_DELETED.
    // Gọi từ ContentVocabularyController.
    @Transactional
    public boolean deleteVocabularyById(Long id) { // hàm deleteVocabularyById: xóa từ vựng theo id (trả boolean)
        VocabularyDTO dto = vocabMap.remove(id); // Xóa khỏi bộ nhớ, nhận bản cũ
        if (vocabularyRepository != null) { // Có DB
            try { // bắt lỗi cho khối lệnh bên dưới
                if (vocabularyRepository.existsById(id)) { // Có trong DB
                    vocabularyRepository.deleteById(id); // Xóa DB
                }
            } catch (Exception e) { // nếu gặp lỗi Exception
                // Bỏ qua lỗi nếu từ không tồn tại trong DB
            }
        }
        if (dto != null) { // Có bản trong bộ nhớ
            broadcastChange("VOCAB_DELETED", Map.of("id", id)); // Phát sự kiện realtime → VocabularyService.broadcastChange() dòng 84
            return true; // Thành công
        }
        return false; // Không tìm thấy
    }

    // ===== DANH SÁCH TÊN CHỦ ĐỀ (không trùng, sắp xếp) =====
    // [Luồng] Chưa thấy nơi nào trong code gọi hàm này
    public List<String> getAllTopics() {
        return vocabMap.values().stream() // Lấy chủ đề từ các từ
                .map(VocabularyDTO::getTopic)
                .filter(Objects::nonNull) // Bỏ null
                .map(String::trim) // Cắt khoảng trắng
                .filter(s -> !s.isEmpty()) // Bỏ rỗng
                .distinct() // Bỏ trùng
                .sorted() // Sắp xếp
                .collect(Collectors.toList());
    }

    // ===== DANH SÁCH LOẠI TỪ (dropdown form từ vựng) =====
    // [Luồng] Gọi từ: ContentVocabularyController.viewVocabularyHierarchy() dòng 160
    public List<String> getAllWordTypes() {
        return Arrays.asList("Danh từ", "Động từ", "Tính từ", "Phó từ", "Cụm từ", "Liên từ", "Đại từ"); // trả Arrays.asList("Danh từ", "Động từ", "Tính từ", "P…
    }

    // ===== THỐNG KÊ (thẻ số liệu Kho từ vựng) =====
    // [Luồng] Gọi từ: ContentPortalController.dashboard() dòng 160, ContentVocabularyController.viewVocabularyHierarchy() dòng 94
    public long getTotalCount() {
        return vocabMap.size(); // Tổng số từ
    }

    // [Luồng] Gọi từ: ContentVocabularyController.viewVocabularyHierarchy() dòng 96
    public long getActiveCount() { // hàm getActiveCount: lấy đang hoạt động đếm (trả long)
        return vocabMap.values().stream().filter(v -> "ACTIVE".equalsIgnoreCase(v.getStatus())).count(); // Số từ ACTIVE
    }

    // [Luồng] Gọi từ: ContentVocabularyController.viewVocabularyHierarchy() dòng 98
    public long getInactiveCount() { // hàm getInactiveCount: lấy Inactive đếm (trả long)
        return vocabMap.values().stream().filter(v -> !"ACTIVE".equalsIgnoreCase(v.getStatus())).count(); // Số từ không ACTIVE
    }

    // [Luồng] Gọi từ: ContentPortalController.dashboard() dòng 162, ContentVocabularyController.viewVocabularyHierarchy() dòng 100
    public int getTotalTopicsCount() { // hàm getTotalTopicsCount: lấy tổng Topics đếm (trả int)
        return topicMap.size(); // Tổng số chủ đề
    }

    // ==========================================
    // CÁC HÀM PHỤC VỤ NGƯỜI DÙNG XEM TỪ VỰNG
    // ==========================================

    // Cấp TOPIK có đang bật không (mặc định bật)
    // [Luồng] Gọi từ: VocabularyService.findActiveImportDuplicate() dòng 683, 710, VocabularyService.getVocabulariesForLearner() dòng 1630, VocabularyService.getTopicsForLearner() dòng 1651
    public boolean isLevelActive(int level) {
        return levelStatusMap.getOrDefault(level, true); // trả kết quả của levelStatusMap.getOrDefault()
    }

    // ===== TỪ VỰNG CHO HỌC VIÊN ===== Lấy danh sách từ vựng ACTIVE của chủ đề và cấp độ để người dùng học.
    // Nếu cấp độ đang ẩn hoặc chủ đề đang ẩn, trả về rỗng. Gọi từ TheoryController.
    public List<VocabularyDTO> getVocabulariesForLearner(Integer level, String topic) {
        if (level != null && !isLevelActive(level)) { // Cấp đang tắt → VocabularyService.isLevelActive() dòng 1623
            return Collections.emptyList(); // Trả rỗng
        }
        if (level != null && topic != null && !topic.trim().isEmpty() && !"ALL".equalsIgnoreCase(topic)) { // Có chọn chủ đề cụ thể
            TopicDTO t = topicMap.get(topicKey(level, topic)); // Chủ đề trong bộ nhớ → VocabularyService.topicKey() dòng 105
            if (t != null && !t.isActive()) { // Chủ đề đang tắt
                return Collections.emptyList(); // Trả rỗng
            }
        }
        return vocabMap.values().stream() // Lọc bộ nhớ đệm
                .filter(v -> "ACTIVE".equalsIgnoreCase(v.getStatus())) // Chỉ từ ACTIVE
                .filter(v -> level == null || (v.getTopikLevel() != null && v.getTopikLevel().equals(level))) // Đúng cấp (nếu có)
                .filter(v -> topic == null || topic.trim().isEmpty() || "ALL".equalsIgnoreCase(topic) || (v.getTopic() != null && v.getTopic().equalsIgnoreCase(topic.trim()))) // Đúng chủ đề (nếu có)
                .sorted(Comparator.comparing(VocabularyDTO::getId)) // Sắp theo id tăng dần
                .collect(Collectors.toList());
    }

    // ===== CHỦ ĐỀ CHO HỌC VIÊN ===== Lấy danh sách chủ đề ACTIVE theo cấp độ cho người dùng học.
    // Nếu cấp độ đang bị ẩn, trả về danh sách rỗng để người học không thấy gì. Gọi từ TheoryController.
    public List<TopicDTO> getTopicsForLearner(Integer level) {
        if (level == null) level = 1; // Mặc định cấp 1
        if (!isLevelActive(level)) { // Cấp đang tắt → VocabularyService.isLevelActive() dòng 1623
            return Collections.emptyList(); // Trả rỗng
        }
        int lvl = level; // Biến final cho lambda
        return topicMap.values().stream() // Lọc chủ đề
                .filter(t -> t.getTopikLevel() != null && t.getTopikLevel() == lvl) // Đúng cấp
                .filter(TopicDTO::isActive) // Chủ đề ACTIVE
                .map(t -> { // Tính số từ ACTIVE của chủ đề
                    long activeCount = vocabMap.values().stream() // activeCount = kết quả vocabMap.values()
                            .filter(v -> v.getTopikLevel() != null && v.getTopikLevel() == lvl // lọc phần tử
                                    && t.getName().equalsIgnoreCase(v.getTopic()) // tiếp biểu thức của dòng trên
                                    && "ACTIVE".equalsIgnoreCase(v.getStatus())) // tiếp biểu thức của dòng trên
                            .count(); // đếm
                    return new TopicDTO(t.getId(), t.getName(), t.getTopikLevel(), t.getDescription(), (int) activeCount, (int) activeCount, t.getStatus()); // Tạo bản sao DTO với số từ ACTIVE
                })
                .sorted(Comparator.comparing(t -> t.getId() != null ? t.getId() : 0L)) // Sắp theo id
                .collect(Collectors.toList());
    }

    // ===== CHỦ ĐỀ GOM THEO CẤP ===== Lấy tất cả chủ đề ACTIVE gom nhóm theo từng cấp TOPIK (1 đến 6) cho trang Lý thuyết của người học (TheoryController).
    // [Luồng] Gọi từ: TheoryController.theory() dòng 166, TheoryController.getAllTopicsGroupedApi() dòng 564
    public Map<Integer, List<TopicDTO>> getAllTopicsGroupedByLevel() {
        Map<Integer, List<TopicDTO>> map = new HashMap<>(); // Map cấp -> danh sách chủ đề
        for (int l = 1; l <= 6; l++) { // Duyệt 6 cấp
            map.put(l, getTopicsForLearner(l)); // Gọi getTopicsForLearner() → VocabularyService.getTopicsForLearner() dòng 1649
        }
        return map; // Trả map
    }
}
