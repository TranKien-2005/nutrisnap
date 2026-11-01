# NutriSnap: Quản lý và tư vấn dinh dưỡng thông minh bằng AI

**Tài liệu nghiên cứu, thiết kế chức năng và kế hoạch triển khai**
Nền tảng: Android Studio (Java, XML) · Cập nhật thông tin: 09/10/2026

> **Lưu ý về độ tin cậy.** Các thông tin về giá, hạn mức miễn phí (Gemini, Firebase, Supabase) thay đổi thường xuyên trong năm 2026 và một số số liệu lấy từ trang tổng hợp của bên thứ ba. Trước khi chốt công nghệ, hãy mở trang chính thức của từng dịch vụ để xác nhận (link ở mục 14). Độ chính xác của các mô hình trên Hugging Face là do tác giả mô hình tự công bố, chưa được kiểm chứng độc lập.

---

## Mục lục

1. [Tóm tắt các quyết định đề xuất](#1-tóm-tắt-các-quyết-định-đề-xuất)
2. [Mục tiêu và phạm vi đề tài](#2-mục-tiêu-và-phạm-vi-đề-tài)
3. [Tài liệu và ứng dụng tham khảo](#3-tài-liệu-và-ứng-dụng-tham-khảo)
4. [Lưu trữ dữ liệu và upload ảnh](#4-lưu-trữ-dữ-liệu-và-upload-ảnh)
5. [AI: Gemini API miễn phí, Hugging Face và dataset](#5-ai-gemini-api-miễn-phí-hugging-face-và-dataset)
6. [Kiến trúc hệ thống](#6-kiến-trúc-hệ-thống)
7. [Chức năng của người dùng (chi tiết)](#7-chức-năng-của-người-dùng-chi-tiết)
8. [Chức năng của admin (chi tiết)](#8-chức-năng-của-admin-chi-tiết)
9. [Yêu cầu phi chức năng](#9-yêu-cầu-phi-chức-năng)
10. [Thiết kế cơ sở dữ liệu](#10-thiết-kế-cơ-sở-dữ-liệu)
11. [Danh sách API backend](#11-danh-sách-api-backend)
12. [Kế hoạch triển khai tuần tự](#12-kế-hoạch-triển-khai-tuần-tự)
13. [Rủi ro và cách giảm thiểu](#13-rủi-ro-và-cách-giảm-thiểu)
14. [Nguồn tham khảo](#14-nguồn-tham-khảo)

---

## 1. Tóm tắt các quyết định đề xuất

| Hạng mục | Đề xuất | Lý do chính |
|---|---|---|
| App | Android Studio, Java, XML, MVVM | Theo yêu cầu của bạn |
| Backend | Python FastAPI | Gọi Gemini và mô hình Hugging Face thuận tiện, giữ khóa API an toàn |
| Cơ sở dữ liệu | **Supabase** (PostgreSQL) | Có luôn Auth và lưu ảnh (Storage) trong gói miễn phí |
| Lưu ảnh | **Supabase Storage** | Xem cảnh báo về Firebase Storage ở mục 4 |
| AI nhận diện chính | **Gemini API** (gói miễn phí qua Google AI Studio) | Hiểu ảnh, trả về JSON, nhận diện được món Việt |
| AI dự phòng / cải thiện | Mô hình Hugging Face tinh chỉnh trên dataset món Việt | Chạy được khi hết hạn mức Gemini, dùng cho phần nghiên cứu |
| Dữ liệu dinh dưỡng | Bảng thành phần thực phẩm Việt Nam (Viện Dinh dưỡng) và USDA | Số liệu dinh dưỡng đáng tin cậy hơn việc để AI tự đoán |
| Admin | Trang web quản trị riêng | Tiết kiệm thời gian so với làm thêm app admin |

**Nguyên tắc thiết kế quan trọng nhất:** để AI *nhận diện món và ước lượng khẩu phần*, còn *giá trị dinh dưỡng* lấy từ cơ sở dữ liệu thực phẩm do bạn quản lý. Cách này ổn định, kiểm soát được và dễ giải thích trong báo cáo.

---

## 2. Mục tiêu và phạm vi đề tài

**Mục tiêu:** xây dựng ứng dụng Android giúp người dùng ghi nhận bữa ăn nhanh bằng cách chụp ảnh, tự tính calo và macro, theo dõi mục tiêu sức khỏe và nhận tư vấn dinh dưỡng cá nhân hóa bằng AI.

**Đối tượng:** người muốn giảm cân, tăng cân, tăng cơ hoặc ăn uống lành mạnh; ưu tiên món ăn Việt.

**Trong phạm vi:** nhận diện món từ ảnh, tính dinh dưỡng, nhật ký, thống kê, chatbot, gợi ý thực đơn, trang quản trị.

**Ngoài phạm vi:** chẩn đoán bệnh, kê đơn chế độ ăn điều trị. Ứng dụng phải ghi rõ không thay thế bác sĩ hay chuyên gia dinh dưỡng.

---

## 3. Tài liệu và ứng dụng tham khảo

### 3.1. Ứng dụng tương tự (dùng cho phần khảo sát hiện trạng)

| Ứng dụng / tài liệu | Điểm đáng tham khảo |
|---|---|
| Case study "AI Calorie Tracking App" (Contra) | Mục tiêu giảm thời gian ghi bữa ăn từ khoảng 5 phút xuống vài giây; luồng: quét ảnh, xác nhận hoặc chỉnh, xem nhận xét hàng tuần |
| ZvážTo (Đại học P. J. Šafárik, Slovakia) | Đồ án có kiến trúc rất giống NutriSnap: app chụp ảnh, REST API lên backend, dịch vụ AI nhận diện, ước lượng dinh dưỡng, lưu vào lịch |
| Cal Vision AI | Nhận diện ảnh, nhập tay, biểu đồ tiến độ, theo dõi nước uống |
| Calora AI | Thêm ghi bằng giọng nói, quét mã vạch, ghi bài tập, theo dõi cân nặng, huy hiệu, công thức tự tạo |
| FoodScan AI | Huấn luyện viên calo AI, lập kế hoạch bữa ăn |
| Foody AI | Kế hoạch dinh dưỡng cá nhân, chuỗi ngày liên tiếp, nhắc ghi bữa ăn |

### 3.2. Bài báo và dataset khoa học

| Tài liệu | Nội dung |
|---|---|
| **Nutrition5k** (arXiv 2103.03375) | Dataset khoảng 5.000 đĩa ăn thực tế có khối lượng và giá trị dinh dưỡng chính xác; nền tảng cho ước lượng calo từ ảnh |
| **VinaFood21** (arXiv 2108.02929) | 13.950 ảnh, 21 món Việt; EfficientNet-B0 đạt khoảng 74,81% |
| **30VNFoods** (IEEE, bộ dữ liệu trên Kaggle) | 25.136 ảnh, 30 món Việt; độ chính xác 77,54%, top-5 đạt 96,07% theo bài báo |
| **Food-101** | 101 loại món, 101.000 ảnh; có điều khoản giấy phép riêng (xem mục 5.4) |
| **Food-R1** (arXiv 2606.04986) | Mô hình ảnh-ngôn ngữ cho phân loại món, nhận diện nguyên liệu, ước lượng calo, tư vấn dinh dưỡng |
| **CalorieLLaVA** (UEC, 2024) | Tinh chỉnh LLaVA trên Nutrition5k để ước lượng calo |
| **Vision-language models boost food composition compilation** (arXiv 2306.01747) | Ước lượng thành phần dinh dưỡng bằng mô hình ảnh-ngôn ngữ |

Từ khóa tìm thêm trên Google Scholar, arXiv, IEEE Xplore: *food image recognition*, *portion size estimation*, *image-based dietary assessment*, *Vietnamese food recognition*, *calorie estimation multimodal LLM*, *personalized nutrition recommendation*.

### 3.3. Tài liệu dinh dưỡng chính thống

- **Nhu cầu dinh dưỡng khuyến nghị cho người Việt Nam 2007** (Viện Dinh dưỡng Quốc gia): dùng làm căn cứ cho mục tiêu dinh dưỡng.
- **Bảng thành phần thực phẩm Việt Nam** (Viện Dinh dưỡng Quốc gia): nguồn dữ liệu chính cho bảng `foods`. Có bản điện tử trên các thư viện số, nhưng bạn nên dùng bản của Viện Dinh dưỡng để trích dẫn.
- **10 lời khuyên dinh dưỡng hợp lý** và tháp dinh dưỡng Việt Nam (đăng trên trang FAO): dùng cho phần nhận xét, cảnh báo.
- **USDA FoodData Central** và **Open Food Facts**: dữ liệu quốc tế và sản phẩm đóng gói.
- Công thức **Mifflin-St Jeor** (BMR), hệ số hoạt động (TDEE), BMI.

---

## 4. Lưu trữ dữ liệu và upload ảnh

### 4.1. Thay đổi quan trọng của Firebase (điều chỉnh gợi ý trước đó)

Trước đây mình gợi ý Firebase Storage để lưu ảnh. Theo các nguồn tìm được, **từ 03/02/2026 Cloud Storage for Firebase không còn dùng được trên gói Spark (miễn phí)**: tạo hoặc giữ bucket đều phải liên kết tài khoản thanh toán (gói Blaze), dù mức dùng rất nhỏ. Vì vậy với đồ án muốn dùng 0 đồng và không cần thẻ, Firebase Storage không còn phù hợp. Phần Auth và Firestore của Firebase vẫn có hạn mức miễn phí.

### 4.2. So sánh các lựa chọn

| Phương án | Ưu điểm | Nhược điểm |
|---|---|---|
| **Supabase** (khuyến nghị) | Một nền tảng có PostgreSQL, Auth, Storage; gói free khoảng 500 MB CSDL, 1 GB file, 50.000 người dùng hoạt động/tháng; có Row Level Security | Dự án free bị **tạm dừng nếu không hoạt động khoảng 1 tuần**; chưa có SDK Java chính thức cho Android (dùng REST qua Retrofit hoặc qua backend) |
| Firebase Auth + Firestore (Spark) + nơi lưu ảnh khác | Auth và Firestore dễ dùng với Android | Phải ghép thêm dịch vụ lưu ảnh; Firestore tính phí theo số lần đọc/ghi |
| Cloudinary hoặc dịch vụ lưu ảnh tương tự | Chuyên cho ảnh, có biến đổi kích thước | Cần tự kiểm tra hạn mức free hiện tại; thêm một dịch vụ để quản lý |
| MongoDB Atlas (gói M0) | Dữ liệu JSON linh hoạt | Không có sẵn lưu file ảnh |

(Các số liệu hạn mức lấy từ trang so sánh bên thứ ba, hãy đối chiếu với supabase.com/pricing.)

### 4.3. Đề xuất cho NutriSnap

```
Android (Java) ──HTTPS──> FastAPI backend ──> Supabase Postgres  (dữ liệu)
                                          ├─> Supabase Storage   (ảnh món ăn)
                                          └─> Gemini API / HF    (AI)
```

- App **không** giữ khóa Supabase service hay khóa Gemini. App chỉ giữ token đăng nhập của người dùng.
- Ảnh được app **nén trước khi upload** (cạnh dài tối đa khoảng 1024 px, JPEG chất lượng khoảng 80%), giúp tiết kiệm dung lượng, băng thông và token của Gemini.
- Bucket ảnh để chế độ **private**; backend trả về *signed URL* có thời hạn khi cần hiển thị.
- Đường dẫn lưu ảnh: `meal-images/{user_id}/{yyyy}/{mm}/{uuid}.jpg`, giúp áp chính sách "mỗi người chỉ truy cập thư mục của mình".
- Đặt vùng máy chủ gần Việt Nam (ví dụ Singapore) để giảm độ trễ.
- Cách giữ dự án Supabase free không bị tạm dừng: có hoạt động định kỳ (một cron nhỏ gọi API) hoặc chủ động đánh thức trước buổi demo/bảo vệ.

### 4.4. Nơi chạy backend miễn phí (cần tự kiểm tra hạn mức hiện tại)

Hugging Face Spaces (Docker), Render, Railway, Google Cloud Run, hoặc chạy trên máy cá nhân kèm ngrok/Cloudflare Tunnel khi demo. Lưu ý các gói free thường "ngủ" khi không có truy cập nên lần gọi đầu có thể chậm.

---

## 5. AI: Gemini API miễn phí, Hugging Face và dataset

### 5.1. Gemini API (gói miễn phí)

**Cách lấy khóa:** vào Google AI Studio, đăng nhập tài khoản Google, tạo API key. Gói miễn phí không yêu cầu thẻ tín dụng.

**Những điều cần biết (theo các nguồn tìm được, cần đối chiếu trang giá chính thức):**
- Gemini API vẫn có gói miễn phí giới hạn tốc độ, phù hợp để làm mẫu và đồ án.
- Từ tháng 4/2026, các mô hình dòng **Pro gần như không còn trong gói free**; dùng dòng **Flash / Flash-Lite**. Một số nguồn liệt kê các mô hình free như 2.5 Flash-Lite, 3 Flash Preview, 3.1 Flash-Lite Preview. Tên mô hình và hạn mức đổi thường xuyên, hãy xem danh sách ngay trong AI Studio.
- Gemini 2.0 Flash đã có thông báo ngừng hỗ trợ từ 01/06/2026, đừng dùng.
- Hạn mức được tính **theo dự án (project), không theo từng khóa**; tạo thêm khóa trong cùng dự án không tăng hạn mức.
- Ở gói miễn phí, **nội dung gửi lên có thể được Google dùng để cải thiện sản phẩm** và có thể bị người xem xét đọc. Vì vậy:
  - không gửi tên, email, thông tin định danh cùng với ảnh;
  - ghi rõ trong chính sách bảo mật và màn hình đồng ý của app;
  - nếu triển khai thật cho người dùng, cần cân nhắc gói trả phí.
- Lỗi `RESOURCE_EXHAUSTED` nghĩa là chạm giới hạn: backend cần có cơ chế thử lại có độ trễ tăng dần, giới hạn số lần quét mỗi người mỗi ngày, và phương án dự phòng (mục 5.5).

**Khuyến nghị:** đặt tên mô hình trong biến môi trường `GEMINI_MODEL` để đổi nhanh khi Google thay đổi.

### 5.2. Mẫu gọi Gemini nhận diện món (backend Python, minh họa)

```python
# pip install google-genai fastapi python-multipart
import os, json
from google import genai
from google.genai import types

client = genai.Client(api_key=os.environ["GEMINI_API_KEY"])
MODEL = os.environ.get("GEMINI_MODEL", "gemini-2.5-flash-lite")  # kiểm tra tên mô hình trong AI Studio

PROMPT = """Bạn là hệ thống nhận diện món ăn cho ứng dụng dinh dưỡng.
Phân tích ảnh và chỉ trả về JSON đúng cấu trúc sau, không thêm chữ nào khác:
{
  "items": [
    {
      "name_vi": "tên món bằng tiếng Việt",
      "name_en": "tên tiếng Anh",
      "estimated_grams": số gam ước lượng,
      "confidence": số từ 0 đến 1,
      "notes": "ghi chú ngắn, ví dụ có thêm trứng, ít rau"
    }
  ],
  "is_food": true hoặc false
}
Quy tắc: tách từng món riêng nếu có nhiều món trên đĩa; nếu ảnh không phải đồ ăn thì
is_food=false và items rỗng; không bịa món khi không chắc, hãy hạ confidence."""

def recognize(image_bytes: bytes, mime: str = "image/jpeg") -> dict:
    resp = client.models.generate_content(
        model=MODEL,
        contents=[types.Part.from_bytes(data=image_bytes, mime_type=mime), PROMPT],
        config=types.GenerateContentConfig(response_mime_type="application/json"),
    )
    return json.loads(resp.text)
```

Sau khi có danh sách món, backend **tra tên món trong bảng `foods` / `food_aliases`** để lấy dinh dưỡng trên 100 g, rồi nhân với số gam ước lượng:

```
calo_món = (kcal_per_100g / 100) × estimated_grams
```

Nếu không khớp món nào trong cơ sở dữ liệu, trả về trạng thái "chưa có dữ liệu" để người dùng chọn món gần nhất hoặc nhập tay, đồng thời đẩy vào hàng chờ cho admin bổ sung.

### 5.3. Mô hình trên Hugging Face có thể dùng

Tất cả thông tin dưới đây là mô tả của tác giả mô hình; hãy tự thử trên ảnh món Việt và đọc kỹ giấy phép trước khi dùng.

**a) Phân loại món ăn (Food-101)**

| Mô hình | Ghi chú |
|---|---|
| `BinhQuocNguyen/food-recognition-model` | Dựa trên EfficientNet-B0, 101 loại món, tác giả nêu độ chính xác trên 85%, giấy phép MIT, có kèm bảng dinh dưỡng cho 101 loại |
| `prithivMLmods/Food-101-93M` | Mô hình SigLIP phân loại 101 món (xem Space minh họa dùng `transformers`) |
| `dwililiya/food101-model-classification` | EfficientNet-B0 tinh chỉnh trên Food-101; không có inference API sẵn, cần tự chạy |
| Hướng dẫn "Image classification" trong tài liệu Transformers | Hướng dẫn chính thức tinh chỉnh ViT trên Food-101, dùng làm mẫu để tinh chỉnh trên dataset món Việt |

Hạn chế: Food-101 gần như không có món Việt (thiếu phở, bún, cơm tấm...). Muốn nhận diện món Việt cần **tinh chỉnh lại** trên dataset món Việt (mục 5.4).

**b) Ước lượng calo từ ảnh**

| Mô hình | Ghi chú |
|---|---|
| `jc-builds/CalorieCLIP` | CLIP ViT-B/32 tinh chỉnh trên Nutrition5k để dự đoán calo |
| `Dralkh/CalorieK` | SigLIP2-base kèm đầu hồi quy, đánh giá trên tập kiểm thử Nutrition5k; có tài liệu so sánh nhiều mô hình |
| `arunapb/nutriingredientnet-v6` | Ước lượng dinh dưỡng từ ảnh RGB; nêu sai số calo khoảng 73,5 kcal; **cảnh báo: huấn luyện với camera chụp từ trên xuống cố định**, góc chụp khác sẽ kém chính xác; chưa có Inference Provider |
| `alexsofonea/Qwen3.5_2B_MLX_Nutrition` | Mô hình ảnh-ngôn ngữ nhỏ trả JSON calo/macro/khối lượng; định dạng MLX nên chủ yếu chạy trên máy Apple Silicon |
| `zy12123/Food-R1` (bài báo arXiv 2606.04986) | Mô hình lớn hơn, thiên về nghiên cứu |

Hạn chế chung: các mô hình calo được huấn luyện chủ yếu trên **ảnh căng-tin phương Tây (Nutrition5k)**, nên với món Việt và ảnh chụp bằng điện thoại thường lệch đáng kể. Hãy coi chúng là phần **thử nghiệm và so sánh** trong báo cáo, không dùng làm nguồn calo duy nhất.

### 5.4. Dataset món ăn

| Dataset | Quy mô | Ghi chú |
|---|---|---|
| **30VNFoods** (Kaggle `quandang/vietnamese-foods`) | 25.136 ảnh, 30 món | Có mã nguồn thu thập, gán nhãn, huấn luyện; repo dùng giấy phép MIT |
| **VinaFood21** | 13.950 ảnh, 21 món | Có bài báo và liên kết dataset trong bài |
| **Roboflow "vietnamese-food"** | khoảng 1.000 ảnh | Chỉ 5 lớp (bánh mì, bột chiên, bún, gỏi cuốn, phở); CC BY 4.0; dùng cho phát hiện đối tượng |
| **Food-101** | 101.000 ảnh | Ảnh thuộc nguồn Foodspotting, không thuộc ETH Zurich; việc dùng ngoài mục đích nghiên cứu khoa học hợp lý cần được cho phép của chủ ảnh. Đồ án học thuật thì ổn, **không nên thương mại hóa** |
| **Nutrition5k** | khoảng 5.000 đĩa | Có khối lượng và dinh dưỡng chuẩn; bài báo gốc nói phương pháp của họ chính xác hơn chuyên gia dinh dưỡng |

### 5.5. Chiến lược AI đề xuất (kết hợp, có dự phòng)

```
Ảnh ──> (1) Gemini (JSON: tên món + gram)
              │ lỗi / hết hạn mức / confidence thấp
              ▼
        (2) Mô hình HF của nhóm (tinh chỉnh trên 30VNFoods) -> tên món
              │
              ▼
        Khớp với bảng foods (Bảng thành phần thực phẩm VN)
              │
              ▼
        Người dùng xác nhận / chỉnh -> lưu nhật ký
              │
              └─> nếu người dùng sửa: ghi vào ai_feedback để admin duyệt
```

Phần "tinh chỉnh mô hình HF trên 30VNFoods" có thể làm trên Google Colab hoặc Kaggle Notebook (cần kiểm tra hạn mức GPU miễn phí hiện tại). Đây là điểm cộng nghiên cứu cho báo cáo: so sánh độ chính xác giữa Gemini, mô hình tự huấn luyện và cách kết hợp.

### 5.6. Chatbot tư vấn dinh dưỡng

- Dùng Gemini (mô hình Flash) với **system prompt** quy định vai trò, giọng điệu, ngôn ngữ tiếng Việt, và giới hạn: không chẩn đoán, không kê đơn, nhắc gặp chuyên gia khi có bệnh lý hoặc triệu chứng.
- Mỗi lần hỏi, backend ghép thêm **ngữ cảnh cá nhân hóa**: mục tiêu, calo mục tiêu, tóm tắt 7 ngày gần nhất, dị ứng, chế độ ăn. Không gửi tên, email.
- Tùy chọn nâng cao (RAG): nạp các tài liệu của Viện Dinh dưỡng và bảng thành phần thực phẩm vào kho vector để câu trả lời bám tài liệu và trích nguồn.
- Giới hạn số tin nhắn mỗi người mỗi ngày để không vượt hạn mức miễn phí.

---

## 6. Kiến trúc hệ thống

```
┌────────────────────────┐        ┌────────────────────────────────┐
│ App Android (Java)     │        │ Trang web Admin                │
│ XML + MVVM             │        │ (HTML/JS hoặc React)           │
│ CameraX/Intent, Retrofit│       └───────────────┬────────────────┘
└───────────┬────────────┘                        │
            │ HTTPS + JWT                         │ HTTPS + JWT (role=admin)
            ▼                                     ▼
        ┌───────────────────────────────────────────────┐
        │              FastAPI backend                  │
        │  auth middleware · rate limit · logging       │
        │  /meals  /foods  /ai  /chat  /admin  ...      │
        └───────┬───────────────┬───────────────┬───────┘
                ▼               ▼               ▼
         Supabase Postgres  Supabase Storage  Gemini API / mô hình HF
         (RLS)              (ảnh private)
```

**Các tầng trong app Android (MVVM):**

```
com.example.nutrisnap
├── ui          (Activity/Fragment, Adapter)
├── viewmodel   (LiveData)
├── data
│   ├── model, repository
│   ├── remote  (ApiService, RetrofitClient, AuthInterceptor)
│   └── local   (Room: cache nhật ký offline)
└── utils       (CalorieCalculator, ImageUtils, DateUtils)
```

**Thư viện Java gợi ý:** Material Components, RecyclerView, Navigation Component, Retrofit + OkHttp + Gson, Glide, Room, ViewModel + LiveData, MPAndroidChart, CameraX (hoặc Intent camera hệ thống), WorkManager (nhắc nhở), Firebase Cloud Messaging (nếu làm push notification).

---

## 7. Chức năng của người dùng (chi tiết)

Ký hiệu ưu tiên: **P1** bắt buộc · **P2** nên có · **P3** mở rộng nếu còn thời gian.

### 7.1. Nhóm tài khoản và hồ sơ

**U01. Đăng ký tài khoản (P1)**
- *Mô tả:* tạo tài khoản mới bằng email và mật khẩu (có thể thêm đăng nhập Google).
- *Đầu vào:* email, mật khẩu, xác nhận mật khẩu, đồng ý điều khoản và chính sách bảo mật.
- *Xử lý:* kiểm tra định dạng email, độ mạnh mật khẩu (tối thiểu 8 ký tự), email chưa tồn tại; tạo tài khoản; gửi email xác nhận nếu bật.
- *Kết quả:* tài khoản được tạo, chuyển sang màn hình thiết lập hồ sơ.
- *Quy tắc:* bắt buộc tích đồng ý điều khoản (có nội dung về dữ liệu sức khỏe và việc ảnh được gửi tới dịch vụ AI).

**U02. Đăng nhập, đăng xuất, quên mật khẩu (P1)**
- *Mô tả:* xác thực người dùng và duy trì phiên.
- *Xử lý:* đăng nhập nhận token (JWT); lưu token an toàn (EncryptedSharedPreferences); tự làm mới token; quên mật khẩu gửi email đặt lại; đăng xuất xóa token cục bộ.
- *Quy tắc:* khóa tạm thời sau nhiều lần sai liên tiếp; tài khoản bị admin khóa sẽ không đăng nhập được và hiện thông báo.

**U03. Thiết lập hồ sơ và mục tiêu sức khỏe (P1)**
- *Mô tả:* thu thập thông tin để cá nhân hóa mọi tính toán và tư vấn.
- *Đầu vào:* họ tên hiển thị, giới tính, ngày sinh, chiều cao, cân nặng, mức vận động, mục tiêu (giảm cân, duy trì, tăng cân, tăng cơ), cân nặng mục tiêu, tốc độ mong muốn, chế độ ăn (bình thường, ăn chay...), dị ứng và thực phẩm kiêng.
- *Xử lý:* kiểm tra giá trị hợp lý (ví dụ chiều cao 100–250 cm); lưu hồ sơ; kích hoạt tính toán U04.
- *Kết quả:* hồ sơ lưu thành công, hiện chỉ số khởi đầu.
- *Quy tắc:* người dưới 18 tuổi, phụ nữ mang thai, người có bệnh lý: hiện cảnh báo cần hỏi chuyên gia và **không đưa ra mục tiêu giảm cân quá mức**.

**U04. Tính chỉ số cơ thể và mục tiêu dinh dưỡng (P1)**
- *Mô tả:* tự động tính BMI, BMR, TDEE, mục tiêu calo và macro mỗi ngày.
- *Xử lý:* BMR theo Mifflin-St Jeor; TDEE = BMR × hệ số hoạt động; điều chỉnh calo theo mục tiêu (giảm hoặc tăng một mức vừa phải mỗi ngày); chia macro theo tỷ lệ (ví dụ protein, carb, fat theo phần trăm calo, có thể chỉnh).
- *Kết quả:* con số mục tiêu hiển thị ở trang chủ; có nút "tính lại" khi đổi cân nặng hoặc mục tiêu.
- *Quy tắc:* đặt **mức calo tối thiểu** để không đề xuất mức quá thấp; luôn hiển thị lưu ý "chỉ mang tính tham khảo".

**U05. Quản lý hồ sơ cá nhân (P1)**
- *Mô tả:* xem và sửa thông tin, đổi mật khẩu, đổi ảnh đại diện.
- *Xử lý:* sửa dữ liệu hồ sơ, đổi mật khẩu cần mật khẩu cũ; ảnh đại diện nén rồi upload lên Storage.

### 7.2. Nhóm ghi nhận bữa ăn

**U06. Chụp hoặc chọn ảnh và nhận diện món bằng AI (P1, chức năng cốt lõi)**
- *Mô tả:* người dùng chụp ảnh món ăn hoặc chọn từ thư viện; hệ thống nhận diện món và ước lượng khẩu phần.
- *Đầu vào:* ảnh; loại bữa (sáng, trưa, tối, phụ) mặc định theo giờ.
- *Xử lý:*
  1. App xin quyền camera, nén ảnh (cạnh dài ≤ 1024 px).
  2. Gửi ảnh tới backend; backend lưu ảnh vào Storage, gọi Gemini, khớp với bảng `foods`, tính dinh dưỡng.
  3. Trả về danh sách món gồm tên, số gam, calo, macro, độ tin cậy.
- *Kết quả:* màn hình kết quả hiển thị từng món kèm tổng calo.
- *Quy tắc và xử lý lỗi:* ảnh không phải đồ ăn thì báo "không nhận ra món ăn" và gợi ý chụp lại; độ tin cậy thấp thì tô nổi bật để người dùng kiểm tra; mất mạng hoặc hết hạn mức AI thì cho phép lưu ảnh và nhập sau (U08) hoặc dùng mô hình dự phòng; có chỉ báo đang xử lý và nút hủy.
- *Nhắc nhở trên giao diện:* "Kết quả là ước lượng, hãy kiểm tra trước khi lưu".

**U07. Xác nhận, chỉnh sửa kết quả và lưu bữa ăn (P1)**
- *Mô tả:* người dùng rà soát kết quả AI, sửa rồi mới lưu vào nhật ký.
- *Thao tác:* đổi tên món (chọn từ cơ sở dữ liệu), kéo thanh hoặc nhập số gam/khẩu phần, xóa món sai, thêm món bị sót, đổi loại bữa và giờ ăn.
- *Xử lý:* khi sửa số gam, tính lại calo và macro ngay; lưu bữa ăn (`meals`) và từng món (`meal_items`).
- *Quy tắc:* nếu người dùng sửa tên món so với AI, tự ghi một bản phản hồi (`ai_feedback`) để admin xem xét (hỏi người dùng đồng ý chia sẻ ảnh để cải thiện mô hình, mặc định tắt).

**U08. Tìm món và nhập thủ công (P1)**
- *Mô tả:* ghi bữa ăn không cần ảnh.
- *Thao tác:* ô tìm kiếm có gợi ý (hỗ trợ không dấu, tên gọi khác, ví dụ "pho bo" tìm ra "Phở bò"); chọn khẩu phần (chén, tô, 100 g...); thêm vào bữa.
- *Mở rộng (P3):* quét mã vạch sản phẩm đóng gói tra qua Open Food Facts; ghi bằng giọng nói.

**U09. Món tự tạo và đề xuất món mới (P2)**
- *Mô tả:* khi món không có trong cơ sở dữ liệu, người dùng tạo món riêng (tên, calo, macro trên khẩu phần) dùng cho riêng mình, hoặc **gửi đề xuất** để admin duyệt thêm vào cơ sở dữ liệu chung.
- *Quy tắc:* món riêng chỉ hiển thị với người tạo; món đề xuất có trạng thái chờ duyệt, được duyệt hoặc bị từ chối kèm lý do.

**U10. Nhật ký ăn uống (P1)**
- *Mô tả:* xem lại mọi bữa ăn theo ngày và theo lịch.
- *Thao tác:* chọn ngày trên lịch; xem từng bữa kèm ảnh, món, calo; sửa, xóa; sao chép một bữa sang ngày khác; đánh dấu bữa thường ăn để thêm nhanh (P2).
- *Quy tắc:* xóa bữa ăn phải hỏi xác nhận và cập nhật lại tổng ngày; chỉ xem và sửa được dữ liệu của chính mình.

### 7.3. Nhóm theo dõi và thống kê

**U11. Trang chủ hôm nay (P1)**
- *Mô tả:* tổng quan nhanh trong ngày.
- *Hiển thị:* calo đã ăn so với mục tiêu (vòng tròn tiến độ), còn lại bao nhiêu; ba macro; các bữa đã ghi; nước đã uống; nút chụp ảnh nổi bật; câu nhận xét ngắn.
- *Quy tắc:* đổi màu cảnh báo khi vượt mục tiêu.

**U12. Thống kê và biểu đồ (P1)**
- *Mô tả:* phân tích xu hướng ăn uống.
- *Hiển thị:* biểu đồ cột calo theo ngày (7 ngày, 30 ngày); biểu đồ tròn tỷ lệ macro; trung bình mỗi ngày; số ngày đạt mục tiêu; món ăn thường gặp; biểu đồ cân nặng.
- *Xử lý:* tổng hợp trên backend hoặc từ dữ liệu Room đã đồng bộ.

**U13. Theo dõi nước uống (P2)**
- *Mô tả:* ghi lượng nước uống mỗi ngày so với mục tiêu (tính theo cân nặng hoặc đặt tay).
- *Thao tác:* bấm nhanh +200 ml, +500 ml hoặc nhập số; xem lịch sử.

**U14. Theo dõi cân nặng và số đo (P2)**
- *Mô tả:* cập nhật cân nặng định kỳ, xem biểu đồ so với mục tiêu.
- *Xử lý:* mỗi lần cập nhật có thể hỏi tính lại mục tiêu calo (U04).

### 7.4. Nhóm tư vấn AI

**U15. Chatbot tư vấn dinh dưỡng (P1)**
- *Mô tả:* hỏi đáp tiếng Việt về dinh dưỡng, có hiểu hồ sơ và nhật ký của chính người dùng.
- *Ví dụ câu hỏi:* "Hôm nay mình ăn đủ protein chưa?", "Món nào thay cơm để ít calo hơn?", "Ăn tối gì sau khi đã ăn 1.500 kcal?"
- *Xử lý:* gửi câu hỏi cùng ngữ cảnh cá nhân hóa (mục 5.6) tới Gemini; lưu lịch sử hội thoại; hiển thị dạng khung chat có trạng thái "đang trả lời".
- *Quy tắc:* câu trả lời có dòng cuối "tham khảo, không thay thế bác sĩ"; từ chối hoặc chuyển hướng với câu hỏi chẩn đoán, thuốc, rối loạn ăn uống; có nút xóa lịch sử; giới hạn số tin nhắn mỗi ngày.
- *Phát hiện rủi ro:* nếu người dùng có dấu hiệu rối loạn ăn uống hoặc muốn ăn kiêng cực đoan, chatbot không đưa con số hạn chế mà khuyên gặp chuyên gia.

**U16. Gợi ý thực đơn (P2)**
- *Mô tả:* tạo thực đơn một ngày hoặc một tuần phù hợp mục tiêu, dị ứng và sở thích.
- *Xử lý:* backend yêu cầu AI đề xuất danh sách món **chỉ lấy từ bảng `foods`** (để có số liệu dinh dưỡng đúng), tính tổng calo từng ngày; cho phép đổi món, và nút "thêm vào nhật ký".
- *Kết quả:* thực đơn có tổng calo và macro gần mục tiêu.

**U17. Nhận xét tự động cuối ngày hoặc cuối tuần (P2)**
- *Mô tả:* tóm tắt ngắn: ăn thừa hoặc thiếu gì, điểm tốt, một gợi ý cải thiện.
- *Xử lý:* tạo bằng AI từ số liệu đã tổng hợp; lưu để không gọi lại nhiều lần.

**U18. Cảnh báo thông minh (P2)**
- *Mô tả:* cảnh báo khi vượt calo mục tiêu, thiếu protein kéo dài, món có chứa chất người dùng đã khai báo dị ứng.
- *Xử lý:* đối chiếu thành phần món với danh sách dị ứng trong hồ sơ.
- *Quy tắc:* không tuyệt đối hóa: ghi "có thể chứa", vì nhận diện từ ảnh không biết hết thành phần.

### 7.5. Nhóm tiện ích

**U19. Nhắc nhở và thông báo (P2)**
- *Mô tả:* nhắc ghi bữa ăn theo giờ người dùng chọn, nhắc uống nước, nhắc cập nhật cân nặng, thông báo từ admin.
- *Xử lý:* lịch nhắc cục bộ bằng WorkManager hoặc AlarmManager; thông báo từ admin qua Firebase Cloud Messaging (P3).
- *Quy tắc:* bật tắt từng loại thông báo; xin quyền thông báo trên Android 13 trở lên.

**U20. Phản hồi nhận diện sai và báo lỗi (P2)**
- *Mô tả:* nút "Kết quả sai?" trên màn hình kết quả; gửi món đúng cùng ghi chú.
- *Xử lý:* tạo bản ghi trong `ai_feedback` với trạng thái chờ duyệt; admin xử lý ở A06.

**U21. Cài đặt (P1)**
- *Nội dung:* ngôn ngữ (Việt, Anh), đơn vị (kg/lb, cm/ft), chế độ tối, thông báo, đồng ý chia sẻ ảnh để cải thiện AI, **xuất dữ liệu cá nhân**, **xóa tài khoản và toàn bộ dữ liệu**, xem điều khoản và chính sách bảo mật, phiên bản app.
- *Quy tắc:* xóa tài khoản phải xác nhận mật khẩu và xóa luôn ảnh trong Storage.

**U22. Thành tựu và chuỗi ngày liên tiếp (P3)**
- *Mô tả:* tăng động lực: chuỗi ngày ghi bữa ăn, huy hiệu (ghi đủ 7 ngày, đạt mục tiêu protein...).

**U23. Chế độ offline và đồng bộ (P3)**
- *Mô tả:* xem nhật ký và ghi nhập tay khi mất mạng bằng Room; tự đồng bộ khi có mạng; xử lý xung đột theo thời gian sửa gần nhất.

---

## 8. Chức năng của admin (chi tiết)

Trang quản trị là một web riêng. Mọi API admin đều kiểm tra `role = admin` ở backend (không chỉ ẩn nút trên giao diện).

**A01. Đăng nhập và phân quyền admin (P1)**
- *Mô tả:* chỉ tài khoản có vai trò quản trị mới vào được trang admin.
- *Vai trò đề xuất:* `super_admin` (toàn quyền, quản lý admin khác), `content_admin` (món ăn, bài viết), `support` (người dùng, phản hồi, chỉ xem dữ liệu cần thiết).
- *Quy tắc:* ghi nhật ký mọi lần đăng nhập; tùy chọn bật xác thực hai lớp.

**A02. Dashboard tổng quan (P1)**
- *Hiển thị:* tổng số người dùng, người dùng mới theo ngày, người dùng hoạt động, số lượt quét ảnh theo ngày, tỷ lệ quét thành công, số phản hồi chờ xử lý, món được ghi nhiều nhất, mức dùng hạn mức AI trong ngày.
- *Xử lý:* tổng hợp từ các bảng; lọc theo khoảng thời gian.

**A03. Quản lý người dùng (P1)**
- *Chức năng:* danh sách có tìm kiếm, lọc theo trạng thái; xem thông tin cơ bản (không xem ảnh bữa ăn trừ khi có lý do hỗ trợ và được ghi log); khóa hoặc mở khóa; đặt lại mật khẩu thông qua email; đổi vai trò (chỉ super_admin).
- *Quy tắc:* khóa tài khoản phải nhập lý do; hạn chế xem dữ liệu sức khỏe cá nhân (nguyên tắc tối thiểu cần thiết).

**A04. Quản lý cơ sở dữ liệu món ăn (P1)**
- *Chức năng:* thêm, sửa, xóa mềm món; trường gồm tên Việt/Anh, tên gọi khác, nhóm món, khẩu phần mẫu, calo/protein/carb/fat/chất xơ/natri trên 100 g, nguồn dữ liệu (ví dụ Bảng thành phần thực phẩm VN, USDA), ảnh minh họa, trạng thái.
- *Nhập hàng loạt:* upload CSV hoặc Excel, xem trước, báo cáo dòng lỗi (thiếu cột, số âm, trùng tên) rồi mới xác nhận nhập.
- *Quy tắc:* kiểm tra hợp lý: kcal ≈ 4×protein + 4×carb + 9×fat (cho phép sai lệch nhỏ), cảnh báo nếu lệch nhiều; xóa mềm để không làm hỏng nhật ký cũ.

**A05. Duyệt món do người dùng đề xuất (P2)**
- *Chức năng:* danh sách đề xuất chờ duyệt; so sánh với món trùng; sửa lại số liệu; duyệt (đưa vào cơ sở dữ liệu chung), từ chối kèm lý do; gộp với món đã có.
- *Kết quả:* người dùng nhận thông báo kết quả.

**A06. Xử lý phản hồi nhận diện sai và quản lý dữ liệu huấn luyện (P2)**
- *Chức năng:* hàng chờ phản hồi gồm ảnh, kết quả AI, nhãn người dùng đề xuất; admin chọn nhãn đúng; đánh dấu "đưa vào tập huấn luyện" (chỉ với ảnh người dùng đã đồng ý chia sẻ); xuất tập ảnh kèm nhãn theo thư mục để tinh chỉnh mô hình.
- *Quy tắc:* ẩn thông tin định danh; khi người dùng rút lại đồng ý huấn luyện: loại ảnh khỏi tập huấn luyện, chặn xem/xuất cho mục đích huấn luyện, giữ nguyên ảnh trong nhật ký của người dùng.

**A07. Giám sát AI (P2)**
- *Chức năng:* xem số lần gọi Gemini, số lần lỗi và hết hạn mức, độ trễ trung bình, tỷ lệ phải chỉnh sửa (đo chất lượng thực tế), tỷ lệ dùng mô hình dự phòng; chọn mô hình đang dùng và mô hình dự phòng; giới hạn số lần quét mỗi người mỗi ngày.
- *Xử lý:* backend ghi mỗi lần gọi vào `ai_requests`.

**A08. Quản lý chatbot (P2)**
- *Chức năng:* chỉnh system prompt, danh sách chủ đề cần từ chối, giới hạn tin nhắn mỗi ngày; xem các cuộc hội thoại **bị báo cáo** (không đọc hội thoại thường); bật hoặc tắt chatbot toàn hệ thống khi có sự cố.

**A09. Quản lý nội dung (P3)**
- *Chức năng:* soạn, đăng, ẩn bài viết kiến thức và mẹo dinh dưỡng; thực đơn mẫu; câu hỏi thường gặp. Có trạng thái nháp và đã đăng.

**A10. Gửi thông báo (P3)**
- *Chức năng:* soạn thông báo, chọn nhóm nhận (tất cả, theo mục tiêu...), đặt lịch gửi, xem lịch sử.

**A11. Báo cáo và xuất dữ liệu (P2)**
- *Chức năng:* báo cáo theo tuần và tháng (người dùng, lượt quét, món phổ biến, chất lượng AI); xuất CSV hoặc PDF; dữ liệu xuất đã ẩn danh.

**A12. Nhật ký hệ thống và audit log (P2)**
- *Chức năng:* ghi mọi thao tác quan trọng của admin (ai, làm gì, lúc nào, trên đối tượng nào, giá trị trước và sau); xem lỗi hệ thống; tìm kiếm và lọc.
- *Quy tắc:* không cho sửa hoặc xóa log.

**A13. Cấu hình hệ thống (P3)**
- *Chức năng:* phiên bản app tối thiểu (buộc cập nhật), bật chế độ bảo trì, các hằng số (calo tối thiểu, giới hạn quét), nội dung điều khoản và chính sách bảo mật.

**A14. Hỗ trợ và yêu cầu xóa dữ liệu (P2)**
- *Chức năng:* xem và trả lời phản hồi, báo lỗi của người dùng; theo dõi yêu cầu xóa dữ liệu cho đến khi hoàn tất, ghi nhận thời điểm hoàn thành.

---

## 9. Yêu cầu phi chức năng

| Nhóm | Yêu cầu |
|---|---|
| Hiệu năng | Nhận diện một ảnh trả kết quả trong thời gian chấp nhận được (mục tiêu dưới khoảng 10 giây), các màn hình thường mở dưới 2 giây |
| Bảo mật | HTTPS; mật khẩu không lưu thô; JWT có hạn; khóa API chỉ ở backend (biến môi trường); bật Row Level Security; bucket ảnh private; kiểm tra loại và kích thước file upload; giới hạn tần suất gọi API |
| Quyền riêng tư | Có chính sách bảo mật; xin đồng ý rõ ràng; cho xuất và xóa dữ liệu; minh bạch việc ảnh được gửi tới dịch vụ AI bên thứ ba; không gửi thông tin định danh cùng ảnh |
| Độ tin cậy | Có cơ chế thử lại và dự phòng khi AI lỗi; cache kết quả; xử lý mất mạng |
| Khả dụng | Giao diện tiếng Việt, hỗ trợ chế độ tối, cỡ chữ dễ đọc; tối thiểu hỗ trợ các phiên bản Android phổ biến (chọn minSdk phù hợp thiết bị thử nghiệm) |
| Bảo trì | Mã tách lớp rõ ràng; có tài liệu API (FastAPI tự sinh Swagger); có kiểm thử cho các hàm tính toán |
| Y tế và đạo đức | Hiển thị tuyên bố không thay thế chuyên gia; có mức calo tối thiểu; xử lý thận trọng với người dưới 18 tuổi, phụ nữ mang thai, người có bệnh lý hoặc có dấu hiệu rối loạn ăn uống |

---

## 10. Thiết kế cơ sở dữ liệu

### 10.1. Các bảng chính (PostgreSQL / Supabase)

```sql
-- Hồ sơ người dùng (gắn với auth.users của Supabase)
create table profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text,
  role text not null default 'user' check (role in ('user','support','content_admin','super_admin')),
  gender text, birth_date date,
  height_cm numeric, weight_kg numeric,
  activity_level text,           -- sedentary, light, moderate, active, very_active
  diet_type text,
  allergies text[] default '{}',
  share_images_for_training boolean not null default false,
  is_locked boolean not null default false,
  created_at timestamptz default now()
);

create table goals (
  id bigserial primary key,
  user_id uuid references profiles(id) on delete cascade,
  goal_type text,                -- lose, maintain, gain, muscle
  target_weight_kg numeric,
  daily_kcal numeric, protein_g numeric, carb_g numeric, fat_g numeric,
  water_ml integer,
  created_at timestamptz default now()
);

-- Cơ sở dữ liệu thực phẩm (dinh dưỡng trên 100 g)
create table foods (
  id bigserial primary key,
  name_vi text not null, name_en text,
  category text,
  kcal_100g numeric not null, protein_100g numeric, carb_100g numeric,
  fat_100g numeric, fiber_100g numeric, sodium_mg_100g numeric,
  default_serving_g numeric, serving_label text,
  source text,                   -- 'VN_FCT', 'USDA', 'custom'
  image_url text,
  owner_id uuid references profiles(id),  -- null = món chung; có giá trị = món riêng của người dùng
  status text not null default 'approved' check (status in ('pending','approved','rejected')),
  is_deleted boolean default false,
  created_at timestamptz default now()
);
create table food_aliases (
  id bigserial primary key,
  food_id bigint references foods(id) on delete cascade,
  alias text not null,           -- lưu cả bản không dấu để tìm kiếm
  alias_unaccent text
);

create table meals (
  id bigserial primary key,
  user_id uuid references profiles(id) on delete cascade,
  meal_type text,                -- breakfast, lunch, dinner, snack
  eaten_at timestamptz not null,
  image_path text,               -- đường dẫn trong Storage
  total_kcal numeric, total_protein numeric, total_carb numeric, total_fat numeric,
  source text,                   -- 'ai', 'manual'
  created_at timestamptz default now()
);
create table meal_items (
  id bigserial primary key,
  meal_id bigint references meals(id) on delete cascade,
  food_id bigint references foods(id),
  name_snapshot text,            -- giữ tên tại thời điểm ghi
  grams numeric not null,
  kcal numeric, protein numeric, carb numeric, fat numeric,
  ai_confidence numeric
);

create table water_logs   (id bigserial primary key, user_id uuid references profiles(id) on delete cascade, amount_ml int, logged_at timestamptz default now());
create table weight_logs  (id bigserial primary key, user_id uuid references profiles(id) on delete cascade, weight_kg numeric, logged_at timestamptz default now());

create table chat_messages (
  id bigserial primary key,
  user_id uuid references profiles(id) on delete cascade,
  role text check (role in ('user','assistant')),
  content text, is_reported boolean default false,
  created_at timestamptz default now()
);

create table ai_requests (       -- giám sát AI
  id bigserial primary key,
  user_id uuid, kind text,       -- 'recognize','chat','menu'
  model text, status text, latency_ms int, error text,
  created_at timestamptz default now()
);
create table ai_feedback (
  id bigserial primary key,
  user_id uuid references profiles(id) on delete set null,
  meal_id bigint references meals(id) on delete set null,
  ai_label text, correct_label text, note text,
  can_use_for_training boolean default false,
  status text default 'pending', -- pending, accepted, rejected
  reviewed_by uuid, reviewed_at timestamptz,
  created_at timestamptz default now()
);

create table articles (id bigserial primary key, title text, body text, status text default 'draft', created_by uuid, created_at timestamptz default now());
create table notifications (id bigserial primary key, title text, body text, target text, scheduled_at timestamptz, sent_at timestamptz, created_by uuid);
create table audit_logs (id bigserial primary key, actor_id uuid, action text, entity text, entity_id text, before jsonb, after jsonb, created_at timestamptz default now());
create table app_settings (key text primary key, value jsonb, updated_at timestamptz default now());
```

### 10.2. Row Level Security (ví dụ)

```sql
alter table meals enable row level security;

create policy "meals_owner_all" on meals
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- Món ăn chung ai cũng đọc được; món riêng chỉ chủ sở hữu
alter table foods enable row level security;
create policy "foods_read" on foods for select
  using (owner_id is null and status = 'approved' or owner_id = auth.uid());
```

Thao tác của admin đi qua backend (dùng khóa service chỉ lưu trên server), không mở trực tiếp từ web admin tới CSDL.

### 10.3. Storage

- Bucket `meal-images` (private): chính sách chỉ cho người dùng đọc/ghi trong thư mục có tên là `user_id` của mình.
- Bucket `food-images` (public hoặc signed URL): ảnh minh họa món do admin tải lên.

---

## 11. Danh sách API backend

| Nhóm | Endpoint | Mô tả |
|---|---|---|
| Auth | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/forgot` | Đăng ký, đăng nhập, làm mới token, quên mật khẩu (có thể gọi thẳng Supabase Auth) |
| Hồ sơ | `GET/PUT /me`, `PUT /me/goal`, `DELETE /me` | Xem, sửa hồ sơ, đặt mục tiêu, xóa tài khoản |
| Món ăn | `GET /foods?q=`, `GET /foods/{id}`, `POST /foods/custom`, `POST /foods/suggest` | Tìm, xem, tạo món riêng, đề xuất món |
| AI | `POST /ai/recognize` (multipart ảnh) | Nhận diện món, trả danh sách món và dinh dưỡng |
| Bữa ăn | `POST /meals`, `GET /meals?date=`, `PUT /meals/{id}`, `DELETE /meals/{id}` | Ghi và quản lý nhật ký |
| Thống kê | `GET /stats/daily?date=`, `GET /stats/range?from=&to=` | Tổng hợp calo, macro |
| Nước, cân nặng | `POST/GET /water`, `POST/GET /weight` | Theo dõi |
| Chat | `POST /chat`, `GET /chat/history`, `DELETE /chat/history`, `POST /chat/{id}/report` | Chatbot |
| Thực đơn | `POST /menu/suggest` | Gợi ý thực đơn |
| Phản hồi | `POST /feedback/recognition` | Báo nhận diện sai |
| Admin | `GET /admin/stats`, `GET/PUT /admin/users`, `CRUD /admin/foods`, `POST /admin/foods/import`, `GET/PUT /admin/feedback`, `GET /admin/ai-usage`, `CRUD /admin/articles`, `POST /admin/notifications`, `GET /admin/audit-logs`, `GET/PUT /admin/settings` | Toàn bộ chức năng quản trị |

Mọi endpoint (trừ đăng ký/đăng nhập) yêu cầu `Authorization: Bearer <JWT>`; endpoint `/admin/*` còn kiểm tra vai trò.

**Mẫu khai báo Retrofit trong Java:**

```java
public interface ApiService {
    @Multipart
    @POST("ai/recognize")
    Call<RecognizeResponse> recognize(@Part MultipartBody.Part image,
                                      @Part("meal_type") RequestBody mealType);

    @GET("meals")
    Call<List<Meal>> getMeals(@Query("date") String date);

    @POST("chat")
    Call<ChatResponse> chat(@Body ChatRequest request);
}
```

---

## 12. Kế hoạch triển khai tuần tự

Kế hoạch giả định khoảng **12–14 tuần** với 2–3 người; hãy co giãn theo thời gian của đồ án. Mỗi giai đoạn có **sản phẩm bàn giao** và **tiêu chí nghiệm thu** để biết khi nào được chuyển sang giai đoạn sau.

### Giai đoạn 0. Chuẩn bị (Tuần 1)
- Chốt phạm vi, phân công, tạo kho mã nguồn (Git) cho app, backend, web admin.
- Đăng ký: Google AI Studio (lấy khóa Gemini), Supabase, Hugging Face, Kaggle.
- Cài môi trường: Android Studio, Python 3.11+, công cụ test API (Postman hoặc Swagger).
- **Bàn giao:** repo, tài khoản dịch vụ, tài liệu yêu cầu tóm tắt.
- **Nghiệm thu:** gọi thử Gemini với 1 ảnh món ăn và nhận được JSON.

### Giai đoạn 1. Phân tích và thiết kế (Tuần 1–2)
- Viết danh sách yêu cầu (từ mục 7, 8, 9), vẽ sơ đồ use case, sơ đồ tuần tự cho luồng chụp ảnh, sơ đồ ERD.
- Vẽ wireframe các màn hình chính (Figma hoặc giấy): đăng nhập, thiết lập hồ sơ, trang chủ, camera, kết quả, nhật ký, thống kê, chatbot, hồ sơ.
- **Bàn giao:** bộ sơ đồ UML/ERD, wireframe.
- **Nghiệm thu:** giảng viên hoặc nhóm duyệt wireframe và ERD.

### Giai đoạn 2. Hạ tầng và cơ sở dữ liệu (Tuần 2–3)
- Tạo dự án Supabase; chạy script SQL mục 10; bật RLS; tạo bucket ảnh và chính sách.
- Dựng khung FastAPI (cấu trúc thư mục, cấu hình biến môi trường, middleware kiểm tra JWT, endpoint `/health`); chạy được trên máy và triển khai bản thử lên dịch vụ free.
- **Bàn giao:** CSDL chạy được, backend có Swagger.
- **Nghiệm thu:** người dùng A không đọc được dữ liệu người dùng B (kiểm thử RLS).

### Giai đoạn 3. Dữ liệu thực phẩm (Tuần 3–4, chạy song song với GĐ 2 và 4)
- Nhập khoảng 100–300 món Việt phổ biến vào `foods` từ Bảng thành phần thực phẩm Việt Nam (nhập tay và CSV), thêm `food_aliases` (tên gọi khác, không dấu).
- Đối chiếu danh sách món với nhãn của 30VNFoods và VinaFood21 để các nhãn nhận diện đều có số liệu dinh dưỡng.
- Viết endpoint `GET /foods?q=` có tìm không dấu.
- **Bàn giao:** file CSV món ăn, endpoint tìm kiếm.
- **Nghiệm thu:** gõ "pho bo", "com tam" tìm ra đúng món.

### Giai đoạn 4. Tài khoản và hồ sơ trên Android (Tuần 4–5)
- Dựng khung app (MVVM, Retrofit, điều hướng); màn hình đăng ký, đăng nhập, quên mật khẩu; lưu token an toàn.
- Màn hình thiết lập hồ sơ và mục tiêu; lớp `CalorieCalculator` (BMI, BMR, TDEE, macro) kèm unit test.
- **Bàn giao:** app đăng ký, đăng nhập, lưu hồ sơ, hiện mục tiêu calo.
- **Nghiệm thu:** đăng ký tài khoản mới, nhập hồ sơ, con số BMR/TDEE khớp với tính tay.

### Giai đoạn 5. Chụp ảnh và nhận diện AI (Tuần 5–7), giai đoạn quan trọng nhất
1. Làm trước **luồng tối thiểu**: Intent mở camera, nén ảnh, upload lên backend.
2. Backend: lưu ảnh vào Storage, gọi Gemini với prompt mục 5.2, phân tích JSON, khớp `foods`, tính dinh dưỡng, ghi `ai_requests`.
3. App: màn hình kết quả, chỉnh tên món và số gam, tính lại tức thì, lưu bữa ăn.
4. Xử lý lỗi: không phải đồ ăn, mất mạng, hết hạn mức (thử lại có độ trễ, thông báo thân thiện).
5. Nâng cấp lên CameraX nếu còn thời gian.
- **Bàn giao:** chụp ảnh, nhận kết quả, sửa và lưu được bữa ăn.
- **Nghiệm thu:** thử ít nhất 30 ảnh món Việt, ghi bảng đúng/sai (làm số liệu cho báo cáo); luồng lỗi không làm app đóng đột ngột.

### Giai đoạn 6. Nhập tay, nhật ký, trang chủ (Tuần 7–8)
- Tìm món và thêm thủ công; màn hình nhật ký theo ngày, sửa, xóa; trang chủ với vòng tròn calo và macro.
- Món tự tạo và đề xuất món (U09).
- **Nghiệm thu:** tổng calo trên trang chủ luôn khớp với tổng các bữa trong nhật ký sau khi thêm, sửa, xóa.

### Giai đoạn 7. Thống kê, nước uống, cân nặng (Tuần 8–9)
- Endpoint thống kê; biểu đồ bằng MPAndroidChart; theo dõi nước và cân nặng.
- **Nghiệm thu:** biểu đồ 7 ngày khớp dữ liệu nhập mẫu.

### Giai đoạn 8. Chatbot và gợi ý thực đơn (Tuần 9–10)
- Endpoint `/chat` với system prompt, ngữ cảnh cá nhân hóa, lưu lịch sử, giới hạn tin nhắn mỗi ngày.
- Màn hình chat; gợi ý thực đơn chỉ chọn món có trong `foods`; nhận xét cuối ngày.
- **Nghiệm thu:** bộ 20 câu hỏi mẫu (bao gồm câu hỏi nhạy cảm như bệnh lý, ăn kiêng cực đoan) trả lời đúng định hướng và có lưu ý an toàn.

### Giai đoạn 9. Trang web admin (Tuần 10–12)
Làm theo thứ tự ưu tiên: A01 đăng nhập và phân quyền → A04 quản lý món ăn (kèm nhập CSV) → A03 quản lý người dùng → A02 dashboard → A06 phản hồi nhận diện sai → A07 giám sát AI → A12 audit log → còn lại (A05, A08–A11, A13, A14).
- **Nghiệm thu:** tài khoản thường gọi `/admin/*` bị từ chối; thao tác admin đều có trong audit log.

### Giai đoạn 10. Tiện ích và hoàn thiện (Tuần 11–12)
- Nhắc nhở và thông báo; cài đặt (xuất dữ liệu, xóa tài khoản); dark mode; đa ngôn ngữ.
- Tùy chọn: quét mã vạch, ghi bằng giọng nói, huy hiệu, offline.

### Giai đoạn 11. Mô hình dự phòng và đánh giá AI (Tuần 11–13, có thể làm sớm hơn bởi một thành viên riêng)
**Cập nhật 01/11/2026: không làm phần huấn luyện mô hình và endpoint dự phòng, xem `docs/21_giai_doan_12_kiem_thu.md`.**
- Tinh chỉnh một mô hình phân loại (ví dụ EfficientNet-B0 hoặc ViT) trên 30VNFoods bằng Colab/Kaggle; đo độ chính xác top-1 và top-5.
- Triển khai thành endpoint dự phòng; thử so sánh với Gemini trên cùng bộ ảnh kiểm thử.
- **Bàn giao:** bảng so sánh Gemini, mô hình tự huấn luyện và phương án kết hợp, dùng cho chương "Đánh giá".

### Giai đoạn 12. Kiểm thử, bảo mật, hoàn thiện (Tuần 13–14)
- Kiểm thử chức năng theo bảng test case; kiểm thử trên nhiều thiết bị và phiên bản Android; kiểm thử tải nhẹ.
- Rà soát bảo mật: không lộ khóa trong APK hoặc Git, RLS đúng, giới hạn tần suất, kiểm tra file upload.
- Hoàn thiện chính sách bảo mật, điều khoản, tuyên bố miễn trừ trách nhiệm.
- Tạo bản APK ký (release), chuẩn bị dữ liệu và tài khoản demo; **đánh thức dự án Supabase trước buổi bảo vệ**.

### Giai đoạn 13. Báo cáo và bảo vệ (Tuần 14)
- Viết báo cáo: tổng quan, khảo sát hiện trạng (mục 3), cơ sở lý thuyết (BMR/TDEE, nhận diện ảnh, LLM), phân tích thiết kế (UML, ERD, kiến trúc), cài đặt, kiểm thử và đánh giá AI, hạn chế và hướng phát triển.
- Làm slide và video demo dự phòng phòng khi mạng hoặc hạn mức AI gặp sự cố.

### Tóm tắt dòng thời gian

| Tuần | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 | 13 | 14 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| GĐ0–1 Chuẩn bị, thiết kế | ■ | ■ | | | | | | | | | | | | |
| GĐ2 Hạ tầng, CSDL | | ■ | ■ | | | | | | | | | | | |
| GĐ3 Dữ liệu món ăn | | | ■ | ■ | | | | | | | | | | |
| GĐ4 Tài khoản, hồ sơ | | | | ■ | ■ | | | | | | | | | |
| GĐ5 Chụp ảnh, AI | | | | | ■ | ■ | ■ | | | | | | | |
| GĐ6 Nhật ký, trang chủ | | | | | | | ■ | ■ | | | | | | |
| GĐ7 Thống kê | | | | | | | | ■ | ■ | | | | | |
| GĐ8 Chatbot, thực đơn | | | | | | | | | ■ | ■ | | | | |
| GĐ9 Web admin | | | | | | | | | | ■ | ■ | ■ | | |
| GĐ10 Tiện ích | | | | | | | | | | | ■ | ■ | | |
| GĐ11 Mô hình dự phòng | | | | | | | | | | | ■ | ■ | ■ | |
| GĐ12–13 Kiểm thử, báo cáo | | | | | | | | | | | | | ■ | ■ |

**Nếu thời gian ngắn hơn**, giữ lại lõi: GĐ 0–2, 3, 4, 5, 6, 7 và phần tối thiểu của GĐ 9 (đăng nhập admin, quản lý món ăn, quản lý người dùng). Chatbot (GĐ 8) làm bản đơn giản. Mô hình dự phòng (GĐ 11) và các tiện ích P3 là phần cộng điểm.

---

## 13. Rủi ro và cách giảm thiểu

| Rủi ro | Cách giảm thiểu |
|---|---|
| Ước lượng khẩu phần và calo từ ảnh sai lệch lớn | Luôn cho người dùng chỉnh; hiển thị độ tin cậy; ghi rõ sai số trong báo cáo; tính dinh dưỡng từ bảng thực phẩm, không để AI tự đoán calo |
| Hết hạn mức Gemini miễn phí hoặc Google đổi chính sách | Biến môi trường tên mô hình; giới hạn quét theo người dùng; cache; mô hình dự phòng; chuẩn bị video demo |
| Dữ liệu gửi qua gói Gemini miễn phí có thể được Google dùng để cải thiện sản phẩm | Không gửi thông tin định danh; thông báo rõ trong màn hình đồng ý; cân nhắc gói trả phí nếu triển khai thật |
| Firebase Storage không còn miễn phí không cần thanh toán | Dùng Supabase Storage (mục 4) |
| Dự án Supabase free bị tạm dừng sau thời gian không hoạt động | Cron gọi định kỳ hoặc đánh thức trước buổi demo |
| Lộ khóa API | Khóa chỉ ở backend; không commit lên Git (dùng `.env`, `.gitignore`); xoay khóa nếu lỡ lộ |
| Dữ liệu sức khỏe nhạy cảm | RLS, bucket private, mã hóa khi truyền, cho xuất và xóa dữ liệu, nguyên tắc tối thiểu cần thiết cho admin |
| Dataset có giới hạn giấy phép (ví dụ Food-101) | Chỉ dùng cho mục đích học thuật; ghi nguồn; không thương mại hóa; ưu tiên dataset có giấy phép rõ (MIT, CC BY) |
| Mô hình HF huấn luyện trên dữ liệu phương Tây, kém với món Việt | Tinh chỉnh trên 30VNFoods/VinaFood21; đánh giá trên ảnh thật của nhóm |
| Người dùng có nguy cơ rối loạn ăn uống hoặc bệnh lý | Calo tối thiểu, câu từ trung tính, chatbot chuyển hướng sang chuyên gia, tuyên bố miễn trừ |
| Trễ tiến độ vì làm quá nhiều tính năng | Làm theo mức ưu tiên P1 → P2 → P3; luôn có bản chạy được sau mỗi giai đoạn |

---

## 14. Nguồn tham khảo

**Ứng dụng và đồ án tương tự**
- Case study AI Calorie Tracking App: https://contra.com/p/OOeMMoQl-ai-calorie-tracking-app-full-case-study
- ZvážTo, Pavol Jozef Šafárik University: https://kpi.fei.tuke.sk/sites/www2.kpi.fei.tuke.sk/files/aktuality/63_0.pdf
- Cal Vision AI: https://apps.apple.com/app/id6749075178
- Calora AI: https://mwm.ai/apps/app/6760260504
- Foody AI: https://mwm.ai/apps/id/6745446856

**Dataset và bài báo**
- Nutrition5k: https://arxiv.org/abs/2103.03375
- VinaFood21: https://arxiv.org/abs/2108.02929
- 30VNFoods (GitHub): https://github.com/18520339/vietnamese-foods · Kaggle: https://www.kaggle.com/quandang/vietnamese-foods · Bài báo IEEE: https://ieeexplore.ieee.org/abstract/document/9530774
- Roboflow Vietnamese Food: https://universe.roboflow.com/nhh/vietnamese-food
- Food-R1: https://arxiv.org/pdf/2606.04986
- CalorieLLaVA (UEC): https://mm.cs.uec.ac.jp/pub/conf24/241201tanabe_0.pdf
- Vision-language models boost food composition compilation: https://arxiv.org/abs/2306.01747
- Food-101 (TFDS catalog, điều khoản giấy phép): https://tensorflow.google.cn/datasets/community_catalog/huggingface/food101?hl=vi

**Mô hình Hugging Face**
- https://huggingface.co/BinhQuocNguyen/food-recognition-model
- https://huggingface.co/dwililiya/food101-model-classification
- https://huggingface.co/jc-builds/CalorieCLIP
- https://huggingface.co/Dralkh/CalorieK
- https://huggingface.co/arunapb/nutriingredientnet-v6
- https://huggingface.co/alexsofonea/Qwen3.5_2B_MLX_Nutrition
- Hướng dẫn tinh chỉnh phân loại ảnh (Transformers): https://huggingface.co/docs/transformers/tasks/image_classification

**Gemini API (kiểm tra trang chính thức trước khi chốt)**
- Trang giá chính thức: https://ai.google.dev/gemini-api/docs/pricing
- Điều khoản API: https://ai.google.dev/gemini-api/terms
- Tổng hợp tham khảo: https://geotoolbox.ai/blog/gemini-api-pricing
- Tổng hợp gói free: https://www.costbench.com/software/llm-api-providers/google-gemini-api/free-plan/

**Lưu trữ và cơ sở dữ liệu**
- Firebase Spark vs Blaze (thay đổi Cloud Storage tháng 2/2026): https://dev.to/androve2k/spark-vs-blaze-the-firebase-pricing-guide-i-wish-id-read-sooner-onb
- So sánh Firebase và Supabase (gói free): https://agentdeals.dev/compare/firebase-vs-supabase
- Supabase vs Firebase 2026: https://cut-the-saas.com/guides/supabase-vs-firebase
- Giá chính thức Supabase: https://supabase.com/pricing

**Dinh dưỡng**
- Nhu cầu dinh dưỡng khuyến nghị cho người Việt Nam 2007 (Viện Dinh dưỡng): https://viendinhduong.vn/vi/lookup/de-tai-nghien-cuu-khoa-hoc/68035d13359ef722321fce06
- Hướng dẫn chế độ ăn dựa trên thực phẩm, Việt Nam (FAO): https://www.fao.org/nutrition/education/food-dietary-guidelines/regions/vietnam/zh/
- Bảng thành phần thực phẩm Việt Nam (bản điện tử trên thư viện số): https://thuvienso.hiu.vn/tag/nhom-thuc-pham-dinh-duong.html
- USDA FoodData Central: https://fdc.nal.usda.gov
- Open Food Facts: https://world.openfoodfacts.org
