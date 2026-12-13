// Gói chứa các Service của hệ thống
package com.hottopik.service;

// Đọc/ghi JSON
import com.fasterxml.jackson.databind.ObjectMapper;
// Entity chung: QuestionRevision, QuestionRevisionRecipient, UserNotification, QuestionReport, WritingSubmission...
import com.hottopik.entity.*;
// Entity đề thi: Question, WritingPrompt, PracticeAttempt, ExamAttempt, ExamItem...
import com.hottopik.entity.exam.*;
// Repository chung
import com.hottopik.repository.*;
// Repository đề thi
import com.hottopik.repository.exam.*;
// Đọc/ghi JSON đáp án đã chọn / được cộng điểm
import com.hottopik.service.exam.CheckedAnswers;
// 1 phương án (chữ hoặc ảnh)
import com.hottopik.service.exam.LearnerExamService.Choice;
// Ảnh chụp nội dung câu hỏi (trước/sau khi sửa)
import com.hottopik.service.QuestionReportService.ReportQuestion;
// Lombok: tạo constructor cho các trường final
import lombok.RequiredArgsConstructor;
// Đánh dấu lớp là Spring Service
import org.springframework.stereotype.Service;
// Giao dịch DB
import org.springframework.transaction.annotation.Transactional;
// Mã trạng thái HTTP
import org.springframework.http.HttpStatus;
// Ngoại lệ mang mã HTTP
import org.springframework.web.server.ResponseStatusException;
// List, Map, Set, Objects, Optional, Locale...
import java.util.*;

// Service ghi nhận 1 lần sửa câu hỏi. Chạy cùng transaction với lần sửa (QuestionBankService / QuestionReportService gọi):
// lưu hai phiên bản (trước/sau), điều chỉnh điểm đúng các lượt đã nộp, gửi mỗi người một thông báo.
// QuestionCorrectionController dùng owned()/adjustments()/read() để hiện trang /cau-hoi-da-sua/{id}
@Service
// Constructor tự sinh cho các trường final
@RequiredArgsConstructor
// Mọi hàm chạy trong transaction
@Transactional
public class QuestionCorrectionService { // khai báo class QuestionCorrectionService
    // Repository phiên bản sửa câu (dbo.question_revisions)
    private final QuestionRevisionRepository revisions;
    // Repository người nhận của phiên bản sửa
    private final QuestionRevisionRecipientRepository recipients;
    // Repository thông báo người dùng
    private final UserNotificationRepository notifications;
    // Repository báo lỗi câu hỏi
    private final QuestionReportRepository reports;
    // Repository lượt luyện tập
    private final PracticeAttemptRepository practices;
    // Repository lượt thi đề
    private final ExamAttemptRepository exams;
    // Repository bài Viết đã nộp
    private final WritingSubmissionRepository writing;
    // Bộ đọc/ghi JSON
    private final ObjectMapper json;
    // Record 1 điều chỉnh điểm: loại (Luyện tập/Đề thi), id lượt, điểm trước, điểm sau, tổng, link xem
    public record Adjustment(String kind, Long attemptId, int before, int after, int total, String link) {}

    // ===== ẢNH CHỤP NỘI DUNG 1 CÂU TRẮC NGHIỆM =====
    // Gồm đề, đoạn văn, script, audio, ảnh, 4 phương án (chữ hoặc ảnh), đáp án, giải thích, id nguồn đề
    // [Luồng] Gọi từ: QuestionCorrectionService.record() dòng 86, QuestionCorrectionService.recordWriting() dòng 92, QuestionBankService.updateWriting() dòng 207, QuestionBankService.update() dòng 244, QuestionReportService.createReport() dòng 160, QuestionReportService.resolveReport() dòng 203 … (+1 nơi khác)
    public ReportQuestion snapshot(Question q) {
        // Nhóm câu và nguồn đề (của câu, hoặc của nhóm)
        var g=q.getGroup();var source=q.getSource()!=null?q.getSource():g==null?null:g.getSource();
        // Dựng ReportQuestion; file media đổi thành link /cau-hoi-da-sua/REV/media/... (media() bên dưới)
        return new ReportQuestion(q.getPromptKo(),g==null?null:g.getPassageKo(),g==null?null:g.getScriptKo(),
            g==null?null:media(g.getAudioFile()),g==null?null:media(g.getImageFile()), // cập nhật g → QuestionCorrectionService.media() dòng 228
            q.options().stream().map(o->isImage(o)?new Choice(null,media(o)):new Choice(o,null)).toList(),q.getAnswerIndex(),q.getExplanationVi(),null,null,null,source==null?null:source.getId()); // gọi q.options() → Question.options() dòng 126 → QuestionCorrectionService.isImage() dòng 225 → QuestionCorrectionService.media() dòng 228
    }
    // ===== ẢNH CHỤP NỘI DUNG 1 ĐỀ VIẾT =====
    // Gồm đề, ảnh biểu đồ, bài mẫu (câu 51–52 ghép ㉠/㉡), ghi chú chấm, dữ liệu biểu đồ, id nguồn đề
    // [Luồng] Gọi từ: QuestionReportService.createReport() dòng 160, QuestionReportService.resolveReport() dòng 203, QuestionReportService.updateWritingAndResolve() dòng 383, QuestionBankService.updateWriting() dòng 207, QuestionBankService.update() dòng 244 …
    public ReportQuestion snapshot(WritingPrompt p) {
        // Dữ liệu biểu đồ JSON (nếu có)
        com.fasterxml.jackson.databind.JsonNode chart=null;
        try {if(p.getChartJson()!=null && !p.getChartJson().isBlank())chart=json.readTree(p.getChartJson());}catch(Exception ex){throw new IllegalArgumentException("Biểu đồ không hợp lệ.");} // đọc JSON biểu đồ (nếu có); JSON sai thì báo lỗi
        // Bài mẫu: câu 51–52 = "㉠ keys1 \n ㉡ keys2 \n bài mẫu"; câu 53–54 = bài mẫu
        String model=p.getNo()<=52 ? "㉠ "+Objects.toString(p.getKeys1(),"")+"\n㉡ "+Objects.toString(p.getKeys2(),"")+"\n"+Objects.toString(p.getModelAnswer(),"") : p.getModelAnswer();
        return new ReportQuestion(p.getPromptKo(),null,null,null,media(p.getChartImage()),List.of(),null,null,model,p.getRubricNote(),chart,p.getSource()==null?null:p.getSource().getId()); // trả kết quả của p.getPromptKo() → QuestionCorrectionService.media() dòng 228
    }
    // ===== GHI NHẬN SỬA CÂU TRẮC NGHIỆM =====
    // before = ảnh chụp trước khi sửa; sau khi sửa lấy snapshot(q) hiện tại
    public QuestionRevision record(Question q,ReportQuestion before,Long reportId,String type,String policy,String note) {
        return record(q.getId(),"MC",before,snapshot(q),reportId,type,policy,note); // trả kết quả của q.getId() → QuestionCorrectionService.record() dòng 96 → QuestionCorrectionService.snapshot() dòng 64
    }
    // ===== GHI NHẬN SỬA ĐỀ VIẾT =====
    // Đề Viết không đổi điểm (NO_SCORE_CHANGE)
    // [Luồng] Gọi từ: QuestionBankService.updateWriting() dòng 213, QuestionReportService.updateWritingAndResolve() dòng 405
    public QuestionRevision recordWriting(WritingPrompt p,ReportQuestion before,Long reportId,String type,String note) {
        return record(p.getId(),"WRITING",before,snapshot(p),reportId,type,"NO_SCORE_CHANGE",note); // trả kết quả của p.getId() → QuestionCorrectionService.record() dòng 96 → QuestionCorrectionService.snapshot() dòng 64
    }
    // ===== HÀM CHÍNH: LƯU PHIÊN BẢN, TÍNH LẠI ĐIỂM, GỬI THÔNG BÁO =====
    // type: CONTENT/ANSWER/IMAGE/AUDIO/SPELLING; policy: RECALCULATE/CREDIT_ANSWERED/NO_SCORE_CHANGE
    private QuestionRevision record(Long qid,String kind,ReportQuestion before,ReportQuestion after,Long reportId,String type,String policy,String note) {
        // Không có thay đổi -> không ghi
        if (Objects.equals(before,after)) return null;
        // Kiểm tra loại sửa và cách xử lý điểm
        if(!Set.of("CONTENT","ANSWER","IMAGE","AUDIO","SPELLING").contains(type)) throw new IllegalArgumentException("Loại sửa lỗi không hợp lệ.");
        if(!Set.of("RECALCULATE","CREDIT_ANSWERED","NO_SCORE_CHANGE").contains(policy)) throw new IllegalArgumentException("Cách xử lý điểm không hợp lệ."); // nếu !Set.of("RECALCULATE","CREDIT_ANSWERED","NO_SCORE_CHANGE").contains(p… -> báo lỗi
        // Đổi đáp án -> bắt buộc tính lại điểm
        boolean keyChanged=!Objects.equals(before.answer(),after.answer());
        if(keyChanged)policy="RECALCULATE"; // nếu keyChanged
        // Tạo bản ghi phiên bản sửa
        QuestionRevision r=new QuestionRevision();r.setQuestionId(qid);r.setKind(kind);r.setReportId(reportId);
        r.setCorrectionType(type);r.setScorePolicy(policy);r.setNote(note==null?"Đã cập nhật câu hỏi.":note); // gọi r.setCorrectionType()
        // Lưu ngay để có id
        revisions.saveAndFlush(r);
        // JSON trước/sau; thay "REV" trong link media bằng id phiên bản
        r.setBeforeJson(serialize(before).replace("/cau-hoi-da-sua/REV/","/cau-hoi-da-sua/"+r.getId()+"/")); // → QuestionCorrectionService.serialize() dòng 222
        r.setAfterJson(serialize(after).replace("/cau-hoi-da-sua/REV/","/cau-hoi-da-sua/"+r.getId()+"/")); // gọi r.setAfterJson() → QuestionCorrectionService.serialize() dòng 222
        // Người nhận -> các điều chỉnh điểm của họ
        Map<Long,List<Adjustment>> audience=new LinkedHashMap<>();
        // Báo lỗi gốc (nếu có)
        QuestionReport report=reportId==null?null:reports.findById(reportId).orElseThrow();
        // Gửi cho mọi người đã làm trừ khi chỉ sửa chính tả mà không đổi đáp án/không cộng điểm
        boolean broadcast=!"SPELLING".equals(type) || keyChanged || "CREDIT_ANSWERED".equals(policy);
        if("MC".equals(kind)) { // nếu "MC".equals(kind)
            // Các lượt luyện tập đã nộp có câu này
            for(PracticeAttempt a:practices.findCompletedWithQuestion(qid.toString())) { // → PracticeAttemptRepository.findCompletedWithQuestion() dòng 15
                // Đáp án học viên đã chọn
                Map<String,String> answers=CheckedAnswers.read(a.getAnswersJson());String selected=answers.get(qid.toString()); // → CheckedAnswers.read() dòng 15
                // Không trả lời -> bỏ qua
                if(selected==null || !selected.matches("[1-4]"))continue;
                // Các câu đã được cộng điểm
                Map<String,String> credited=CheckedAnswers.read(a.getCreditedAnswersJson()); // → CheckedAnswers.read() dòng 15
                // Trước: đúng nếu đã được cộng hoặc chọn đúng đáp án cũ
                boolean oldCorrect=credited.containsKey(qid.toString()) || selected.equals(String.valueOf(before.answer()));
                // CREDIT_ANSWERED -> cộng điểm cho mọi người đã trả lời
                if("CREDIT_ANSWERED".equals(policy))credited.put(qid.toString(),"1");
                // Sau: đúng nếu được cộng hoặc chọn đúng đáp án mới
                boolean newCorrect=credited.containsKey(qid.toString()) || selected.equals(String.valueOf(after.answer()));
                // Điểm mới = điểm cũ + (sau) - (trước), kẹp 0..total; NO_SCORE_CHANGE giữ nguyên
                int old=a.getScore(), updated=old;
                if(!"NO_SCORE_CHANGE".equals(policy))updated=Math.max(0,Math.min(a.getTotal(),old+(newCorrect?1:0)-(oldCorrect?1:0))); // nếu !"NO_SCORE_CHANGE".equals(policy)
                a.setScore(updated);a.setCreditedAnswersJson(CheckedAnswers.write(credited)); // gọi a.setScore() → CheckedAnswers.write() dòng 22
                // Thêm vào danh sách người nhận (broadcast, hoặc chính người báo lỗi)
                if(broadcast || report!=null && Objects.equals(report.getUserId(),a.getUserId())) audience.computeIfAbsent(a.getUserId(),id->new ArrayList<>())
                    .add(new Adjustment("Luyện tập",a.getId(),old,updated,a.getTotal(),"/practice/result/"+a.getId()+"#question-"+qid)); // gọi tiếp add()
            }
            // Các lượt thi đề đã nộp có câu này
            for(ExamAttempt a:exams.findCompletedWithQuestion(qid)) { // → ExamAttemptRepository.findCompletedWithQuestion() dòng 20
                // Đáp án đã chọn và câu đã được cộng (khóa "q{itemId}")
                Map<String,String> answers=CheckedAnswers.read(a.getAnswersJson()), credited=CheckedAnswers.read(a.getCreditedAnswersJson()); // → CheckedAnswers.read() dòng 15
                int old=a.getCorrect(), delta=0;boolean answered=false; // old = kết quả a.getCorrect()
                // 1 câu có thể xuất hiện ở nhiều vị trí trong đề
                for(ExamItem i:a.getExam().getItems()) {
                    if(!qid.equals(i.getQuestion().getId()))continue; // nếu !qid.equals(i.getQuestion().getId()) -> bỏ qua
                    String key="q"+i.getId(), selected=answers.get(key); // key = kết quả i.getId()
                    if(selected==null || !selected.matches("[1-4]"))continue;answered=true; // nếu selected==null hoặc !selected.matches("[1-4]") -> bỏ qua
                    // Đúng trước khi sửa
                    boolean was=credited.containsKey(key)||selected.equals(String.valueOf(before.answer()));
                    if("CREDIT_ANSWERED".equals(policy))credited.put(key,"1"); // nếu "CREDIT_ANSWERED".equals(policy)
                    // Đúng sau khi sửa; cộng dồn chênh lệch
                    boolean now=credited.containsKey(key)||selected.equals(String.valueOf(after.answer()));delta+=(now?1:0)-(was?1:0);
                }
                // Không trả lời câu này -> bỏ qua
                if(!answered)continue;
                // Số câu đúng mới (kẹp 0..total)
                int updated="NO_SCORE_CHANGE".equals(policy)?old:Math.max(0,Math.min(a.getTotal(),old+delta));
                a.setCorrect(updated);a.setCreditedAnswersJson(CheckedAnswers.write(credited)); // gọi a.setCorrect() → CheckedAnswers.write() dòng 22
                if(broadcast || report!=null && Objects.equals(report.getUserId(),a.getUserId()))audience.computeIfAbsent(a.getUserId(),id->new ArrayList<>()) // nếu broadcast hoặc report!=null và Objects.equals(report.getUserId(),a.ge…
                    .add(new Adjustment("Đề thi",a.getId(),old,updated,a.getTotal(),"/ket-qua/"+a.getId()+"#question-"+qid)); // gọi tiếp add()
            }
        } else { // trường hợp còn lại
            // Đề Viết: học viên đã nộp bài Viết luyện tập cho đề này
            for(WritingSubmission w:writing.findByPayloadKey("%\"promptId\":"+qid+"%")) { // → WritingSubmissionRepository.findByPayloadKey() dòng 14
                // Kiểm tra lại promptId thật trong JSON
                try {if(json.readTree(w.getPayload()).path("promptId").asLong()!=qid)continue;}catch(Exception ex){throw new IllegalStateException(ex);}
                if(broadcast)audience.computeIfAbsent(w.getLearnerId(),id->new ArrayList<>()); // nếu broadcast
            }
            // Học viên đã viết bài cho đề này trong lượt thi đề (khóa "w{qid}" có nội dung)
            for(ExamAttempt a:exams.findCompletedWriting("%\"w"+qid+"\":%")) // → ExamAttemptRepository.findCompletedWriting() dòng 23
                if(broadcast && !Objects.toString(CheckedAnswers.read(a.getAnswersJson()).get("w"+qid),"").isBlank())audience.computeIfAbsent(a.getUserId(),id->new ArrayList<>()); // nếu broadcast và !Objects.toString(CheckedAnswers.read(a.getAnswersJson()… → CheckedAnswers.read() dòng 15
        }
        // Người báo lỗi nhận kết quả xử lý kể cả báo từ màn xem đề; không gửi cho người chưa làm khác.
        if(report!=null)audience.computeIfAbsent(report.getUserId(),id->new ArrayList<>());
        // Lưu người nhận và tạo thông báo
        for(var entry:audience.entrySet()) {
            // Bản ghi người nhận kèm JSON điều chỉnh điểm
            QuestionRevisionRecipient recipient=new QuestionRevisionRecipient();recipient.setRevisionId(r.getId());recipient.setUserId(entry.getKey());recipient.setAdjustmentsJson(serialize(entry.getValue()));recipients.save(recipient); // → QuestionCorrectionService.serialize() dòng 222
            // Người báo lỗi nhận thông báo REPORT_RESOLVED riêng có link bản so sánh, tránh hai thông báo cùng lần sửa.
            if(report!=null && Objects.equals(report.getUserId(),entry.getKey()))continue;
            // Thông báo QUESTION_CORRECTED
            UserNotification n=new UserNotification();n.setUserId(entry.getKey());n.setType("QUESTION_CORRECTED");
            n.setTitle("Câu hỏi bạn đã làm được cập nhật"); // gọi n.setTitle()
            // Nội dung: liệt kê lượt có điểm thay đổi "Loại #id: trước → sau/tổng"
            String message="Đã sửa câu hỏi. "+entry.getValue().stream().filter(a->a.before()!=a.after()).map(a->a.kind()+" #"+a.attemptId()+": "+a.before()+" → "+a.after()+"/"+a.total()).collect(java.util.stream.Collectors.joining("; "));
            // Đề Viết -> nội dung riêng
            if("WRITING".equals(kind))message="Đề Viết bạn đã làm được sửa. Điểm Giáo viên được giữ nguyên, cần Giáo viên đánh giá nếu nội dung sửa ảnh hưởng bài chấm.";
            // Cắt tối đa 1000 ký tự, link tới trang so sánh, lưu
            n.setMessage(message.substring(0,Math.min(1000,message.length())));n.setLink("/cau-hoi-da-sua/"+r.getId());notifications.save(n);
        }
        // Phiên bản đã lưu
        return r;
    }
    // Phiên bản sửa mới nhất của 1 báo lỗi
    // [Luồng] Gọi từ: QuestionReportController.viewReportDetail() dòng 171, QuestionReportService.resolveReport() dòng 234
    @Transactional(readOnly=true)
    public Optional<QuestionRevision> byReport(Long id){return revisions.findTopByReportIdOrderByIdDesc(id);} // hàm byReport: báo lỗi bởi (trả Optional<QuestionRevision>) → QuestionRevisionRepository.findTopByReportIdOrderByIdDesc() dòng 9
    // ===== ĐỌC PHIÊN BẢN SỬA CÓ KIỂM TRA QUYỀN =====
    // editor (Content Manager) xem mọi phiên bản; học viên chỉ xem nếu là người nhận, ngược lại HTTP 404
    // [Luồng] Gọi từ: QuestionCorrectionController.detail() dòng 53, QuestionCorrectionController.media() dòng 81
    @Transactional(readOnly=true)
    public QuestionRevision owned(Long id,Long userId,boolean editor){ // hàm owned: owned (trả QuestionRevision)
        QuestionRevision r=revisions.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)); // r = kết quả revisions.findById()
        if(!editor && recipients.findByRevisionIdAndUserId(id,userId).isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND); // nếu !editor và recipients.findByRevisionIdAndUserId(id,userId) rỗng -> báo lỗi → QuestionRevisionRecipientRepository.findByRevisionIdAndUserId() dòng 9
        return r; // trả r
    }
    // ===== CÁC ĐIỀU CHỈNH ĐIỂM CỦA 1 NGƯỜI TRONG 1 PHIÊN BẢN =====
    // [Luồng] Gọi từ: QuestionCorrectionController.detail() dòng 61, QuestionReportController.viewReportDetail() dòng 175, QuestionReportService.resolveReport() dòng 234
    @Transactional(readOnly=true)
    public List<Adjustment> adjustments(Long id,Long userId){ // hàm adjustments: adjustments (trả List<Adjustment>)
        // Đọc JSON adjustments của người nhận thành List<Adjustment>; không có -> rỗng
        return recipients.findByRevisionIdAndUserId(id,userId).map(r->{try{return json.readValue(r.getAdjustmentsJson(),new com.fasterxml.jackson.core.type.TypeReference<List<Adjustment>>(){});}catch(Exception ex){throw new IllegalStateException(ex);}}).orElse(List.of()); // → QuestionRevisionRecipientRepository.findByRevisionIdAndUserId() dòng 9
    }
    // Đọc JSON trước/sau thành ReportQuestion
    public ReportQuestion read(String raw){try{return json.readValue(raw,ReportQuestion.class);}catch(Exception ex){throw new IllegalStateException(ex);}}
    // Hàm phụ: đối tượng -> JSON
    // [Luồng] Gọi từ: QuestionCorrectionService.record() dòng 111, 112, 182
    private String serialize(Object v){try{return json.writeValueAsString(v);}catch(Exception ex){throw new IllegalStateException(ex);}}
    // Hàm phụ: giá trị phương án là tên file ảnh không
    // [Luồng] Gọi từ: QuestionCorrectionService.snapshot() dòng 70
    private static boolean isImage(String value){return value!=null && value.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|gif|webp)$");}
    // Hàm phụ: tên file -> link /cau-hoi-da-sua/REV/media/{tên đã mã hóa} ("REV" được thay bằng id phiên bản khi lưu)
    // [Luồng] Gọi từ: QuestionCorrectionService.snapshot() dòng 69, 70, QuestionCorrectionService.snapshot() dòng 81
    private static String media(String filename){return filename==null || filename.isBlank()?null:"/cau-hoi-da-sua/REV/media/"+org.springframework.web.util.UriUtils.encodePathSegment(filename,java.nio.charset.StandardCharsets.UTF_8);}
}
