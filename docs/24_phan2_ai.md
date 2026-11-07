# Phần 2 — AI thông minh hơn (không tốn thêm lượt gọi)

Ngày 07/11/2026. Vẫn dùng Gemini gói miễn phí (`GEMINI_MODEL`), mọi thay đổi nằm trong **cùng một lượt** `/ai/recognize`.

## 1. Ba thay đổi

| Mục | Thay đổi | Ở đâu |
|---|---|---|
| A5 Thước đo | Prompt yêu cầu ước lượng **phần nhìn thấy**, không dùng khẩu phần chuẩn; lấy chén cơm (miệng 11–12 cm), đôi đũa (~24 cm), muỗng canh (~14 cm), đĩa (20–24 cm), tô phở (18–20 cm) làm thước đo | `gemini_service.PROMPT` |
| B2 Lời bình | Gemini trả thêm `comment`: một câu vui, cụ thể về bữa ăn. Người dùng chọn giọng **Bạn thân / Bà nội / Đầu bếp** trong Cài đặt; app gửi `voice` kèm ảnh | `meal_comment.py`, `AppSettings.commentVoice` |
| B7 Mâm cơm chung | Mỗi món có `shared` (món đặt giữa mâm). Gemini đoán `diners` theo số chén riêng / bộ đũa. Thẻ kết quả hỏi "Mâm này mấy người ăn?" và chia số gam món chung | `QuickSaveRule.forDiners`, `SnapPanelFragment` |

## 2. Quyết định để bảo vệ đồ án

- **Lời bình lọc chặt, thà bỏ còn hơn sai:** câu có calo / kcal / kg, cân nặng, giảm / tăng cân, ăn kiêng, nhịn ăn, ăn ít / ăn nhiều, bệnh, thuốc, hoặc từ phán xét (`safety.judgmental_words`) thì backend trả `comment = null`. So khớp trên chuỗi bỏ dấu theo ranh giới từ ("ngày" không bị nhầm thành "gầy"). Câu dài quá 160 ký tự được cắt ở dấu câu gần nhất, không cắt được thì bỏ.
- **Trường phụ không làm hỏng lượt nhận diện:** `comment`, `diners`, `shared` đều tùy chọn và không có giới hạn cứng trong model Gemini; lọc và kẹp (diners 1–12) sau khi đọc. Gemini trả kiểu cũ vẫn hợp lệ.
- **Số người ăn do người dùng chốt:** AI chỉ gợi ý mặc định; không đoán được thì mặc định 2. Chỉ món `shared` bị chia, phần riêng (chén cơm, tô phở) giữ nguyên. Số gam gửi `POST /meals` là phần của một người, backend vẫn tự tính dinh dưỡng từ CSDL.
- **Tương thích hai chiều:** app cũ bỏ qua trường mới; app mới với backend cũ không có lời bình, không có ô số người. FastAPI bỏ qua trường form `voice` lạ ở backend cũ.

## 3. Kiểm thử

| Bộ | Kết quả |
|---|---|
| `backend/tests/test_p2_ai_comment.py` (lọc lời bình, kẹp số người, prompt có thước đo + giọng trong một phần văn bản, not_food xóa lời bình, phản hồi kiểu cũ, API trả `comment` / `diners_hint` / `shared`, giọng lạ bị 422) | Đạt; toàn bộ offline 474/474 |
| `QuickSaveRuleTest` (chia món chung, giữ nguyên kết quả gốc, kẹp 1–12, tối thiểu 0,1 g) | Đạt; `testDebugUnitTest`, `assembleDebug`, `lintDebug` (0 lỗi) |

Chưa kiểm thử: Gemini thật trả `shared` / `diners` / `comment` đúng đến đâu với mâm cơm thật — cần deploy Render rồi chụp trên điện thoại thật.
