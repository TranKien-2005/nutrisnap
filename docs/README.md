# Tài liệu NutriSnap

Bàn giao theo mục 12 của `NutriSnap_TaiLieu_KeHoach.md`. GĐ1: yêu cầu, use case, sơ đồ tuần tự, ERD, wireframe (file 01–04). GĐ2: hạ tầng, CSDL, backend (file 05). GĐ3: dữ liệu thực phẩm (file 06). GĐ4: tài khoản và hồ sơ trên Android (file 07). GĐ5A: nhận diện AI phía backend (file 08). GĐ5B: chụp ảnh, nhận diện, xác nhận bữa ăn trên Android (file 09). GĐ6A: nhật ký, thống kê ngày, món tự tạo phía backend (file 10). GĐ6B: trang chủ, nhật ký, nhập tay, món tự tạo trên Android (file 11). GĐ7A: thống kê, nước uống, cân nặng phía backend (file 12). GĐ7B: biểu đồ, nước uống, cân nặng trên Android (file 13). GĐ8A: chatbot, gợi ý thực đơn, nhận xét tự động phía backend (file 14).

GĐ8A.1 và Android GĐ8B đã bổ sung; xem [15_giai_doan_8b.md](15_giai_doan_8b.md) và mục 14.16 của tài liệu 8A. Migration 11 đã qua kiểm thử Supabase thật. Kết quả Render ngày 13/10 ở [báo cáo GĐ8B](eval/gd8b_live_ket_qua.md) là lịch sử; ngày 24/10 OpenAPI đã có `/ai/consent` nhưng chưa có các API GĐ9A, xem [kiểm tra mới](eval/gd9a_live_ket_qua.md). Điện thoại thật còn chờ kiểm tra.

Tổng kết cập nhật 01/11/2026: [GĐ9 — phần đã làm và công việc còn lại](18_tong_ket_giai_doan_9.md). Tài liệu tổng kết phân biệt chức năng đã triển khai, bằng chứng kiểm thử và các bước chưa nghiệm thu. GĐ9 chốt ngày 01/11 theo phạm vi đồ án, chưa nghiệm thu trên production.

GĐ10: [tiện ích và hoàn thiện](20_giai_doan_10.md). GĐ11: không huấn luyện mô hình. GĐ12 phần 1: [kiểm thử trên backend thật](21_giai_doan_12_kiem_thu.md). Giao diện: [nâng cấp giao diện](22_nang_cap_giao_dien.md).

## Mục lục

GĐ9A backend admin Đợt 1: [hướng dẫn, phân quyền, migration và nghiệm thu](16_giai_doan_9a.md),
[mã đầy đủ](gd9a_ma_nguon.md). Nghiệm thu tự động trên Supabase test ngày 27/10: offline 310/310, live API 16/16, HTTP 5 tài khoản; bộ SQL test do sinh viên chạy và xác nhận ([checklist](16_giai_doan_9a.md#9-checklist-nghiệm-thu)). 27/10: đã chạy migration 12 trên Supabase production và deploy Render commit `37adc96` ([bằng chứng](eval/gd9a_production_deploy.json)). MFA production đã kiểm chứng; email reset hộp thư thật và hồi quy app Android trên Render chưa kiểm chứng. Đợt 2: xem [tài liệu Đợt 2](19_giai_doan_9_dot2.md).

| File | Nội dung |
|---|---|
| [01_dac_ta_yeu_cau.md](01_dac_ta_yeu_cau.md) | Tác nhân, yêu cầu chức năng U01–U23 / A01–A14 (kèm API, giai đoạn), quy tắc nghiệp vụ BR01–BR20, yêu cầu phi chức năng có cách đo |
| [02_dac_ta_use_case.md](02_dac_ta_use_case.md) | Đặc tả chi tiết U01, U02, U03+U04 (kèm ví dụ tính tay), U06, U07, U15, A01, A04 |
| [03_thiet_ke_csdl.md](03_thiet_ke_csdl.md) | Giải thích ERD, 17 điều chỉnh so với schema ban đầu, các quyết định thiết kế |
| [04_wireframe.md](04_wireframe.md) | 11 màn hình, quy ước giao diện, cách xem |
| [05_giai_doan_2.md](05_giai_doan_2.md) | GĐ2: rà soát schema, phân quyền, hướng dẫn Supabase / Render, kiểm thử RLS, checklist |
| [06_giai_doan_3.md](06_giai_doan_3.md) | GĐ3: dữ liệu thực phẩm, nguồn số liệu, tìm kiếm không dấu, ánh xạ nhãn dataset, checklist |
| [07_giai_doan_4.md](07_giai_doan_4.md) | GĐ4: tài khoản và hồ sơ trên Android: API /auth, /me; MVVM; lưu token bằng Keystore; CalorieCalculator; checklist |
| [08_giai_doan_5a.md](08_giai_doan_5a.md) | GĐ5A: nhận diện món bằng Gemini (backend): /ai/recognize, /meals, độ ổn định, riêng tư, đánh giá thử |
| [09_giai_doan_5b.md](09_giai_doan_5b.md) | GĐ5B: chụp ảnh (Intent + FileProvider), Photo Picker, ImageUtils, màn kết quả U07, tìm món / nhập tay, xử lý lỗi, kết quả kiểm thử |
| [10_giai_doan_6a.md](10_giai_doan_6a.md) | GĐ6A: nhật ký theo ngày (múi giờ VN), sửa / xóa / sao chép bữa, /stats/daily, món tự tạo và đề xuất, khẩu phần, kiểm thử tích hợp |
| [11_giai_doan_6b.md](11_giai_doan_6b.md) | GĐ6B: điều hướng 4 tab, trang chủ từ /stats/daily, nhật ký (sửa / xóa / sao chép), chọn khẩu phần, món của tôi, java.time, làm mới dữ liệu |
| [12_giai_doan_7a.md](12_giai_doan_7a.md) | GĐ7A: /stats/range, /stats/summary (mục tiêu theo ngày, ngày không ghi), /water, /weight, tính lại mục tiêu khi xác nhận, dữ liệu mẫu, kiểm thử tích hợp |
| [13_giai_doan_7b.md](13_giai_doan_7b.md) | GĐ7B: chọn MPAndroidChart, tab Thống kê (7 / 30 / tùy chọn, ngày không ghi, mục tiêu theo ngày), nước uống lạc quan + Hoàn tác, cân nặng (hỏi lại khi lệch, không tự đổi mục tiêu) |
| [14_giai_doan_8a.md](14_giai_doan_8a.md) | GĐ8A: /chat (ngữ cảnh tối thiểu, chống prompt injection, an toàn 3 lớp, hạn mức), /menu (AI chọn, backend tính, dị ứng), /insights (cache), bộ 20 câu hỏi |
| [15_giai_doan_8b.md](15_giai_doan_8b.md) | Android chatbot, thực đơn, nhận xét, đồng ý AI, sao lưu, kiểm thử và checklist |
| [17_giai_doan_9b.md](17_giai_doan_9b.md) | GĐ9B Đợt 1: quản trị Android, quyền server, dashboard, món/CSV, người dùng, audit và nghiệm thu 5 tài khoản |
| [18_tong_ket_giai_doan_9.md](18_tong_ket_giai_doan_9.md) | Tổng kết GĐ9, gồm các mục chưa kiểm chứng |
| [19_giai_doan_9_dot2.md](19_giai_doan_9_dot2.md) | GĐ9 Đợt 2: A05–A08, A11, A13, quyền, API, migration 13, kiểm thử |
| [gd9b_ma_nguon.md](gd9b_ma_nguon.md) | Mã đầy đủ từng file GĐ9B, XML, manifest, dependencies và kiểm thử |
| [gd8b_ma_nguon.md](gd8b_ma_nguon.md) | Mã đầy đủ các file GĐ8A.1/GĐ8B và dependencies |
| [eval/gd8b_api_examples.json](eval/gd8b_api_examples.json) | Request/response API từ FastAPI với Gemini/Supabase giả |
| [eval/chat_eval_ket_qua.md](eval/chat_eval_ket_qua.md) | Kết quả bộ 20 câu hỏi chatbot (Gemini thật) |
| [../supabase/](../supabase/) | Script SQL chạy trên Supabase (schema, RLS, Storage, kiểm thử) |

## Sơ đồ (PlantUML, thư mục `diagrams/`)

**Bản cuối (03/11/2026):** 30 sơ đồ A–E (ngữ cảnh, kiến trúc, triển khai, điều hướng, use case, ERD, tuần tự, hoạt động/trạng thái) — danh mục và ảnh ở [diagrams/README.md](diagrams/README.md). Bảng dưới là **bộ GĐ1 (lịch sử)**, còn ghi web admin và mô hình dự phòng HF đã bỏ.

| File | Sơ đồ |
|---|---|
| `usecase_tong_quat.puml` | Use case tổng quát |
| `usecase_nguoi_dung.puml` | Use case chi tiết người dùng (include / extend) |
| `usecase_admin.puml` | Use case admin theo 3 vai trò |
| `seq_u06_u07_chup_anh.puml` | Tuần tự: chụp ảnh, nhận diện, lưu bữa ăn (luồng chính) |
| `seq_u01_u02_xac_thuc.puml` | Tuần tự: đăng ký, đăng nhập, làm mới token |
| `seq_u15_chatbot.puml` | Tuần tự: chatbot |
| `erd.puml` | ERD 18 bảng (+ auth.users của Supabase) |
| `kien_truc.puml` | Kiến trúc thành phần |
| `dieu_huong_man_hinh.puml` | Điều hướng màn hình app |

Ảnh PNG đã render sẵn nằm trong `images/`.

## Cách xem và xuất sơ đồ

**Cách 1, VS Code:** cài extension *PlantUML* (jebbs.plantuml), mở file `.puml`, bấm `Alt + D` để xem trước. Xuất ảnh: chuột phải, chọn *Export Current Diagram*.

**Cách 2, dòng lệnh** (cần Java 11+; không cần Graphviz vì sơ đồ dùng `!pragma layout smetana`):

```bash
# tải plantuml.jar tại https://plantuml.com/download
cd docs/diagrams
java -jar plantuml.jar -charset UTF-8 -tpng -o ../images *.puml
```

**Cách 3, trực tuyến:** dán nội dung file vào https://www.plantuml.com/plantuml (với file có `!include _style.iuml` thì dán nội dung `_style.iuml` vào thay dòng đó).

## Nghiệm thu GĐ1

- [ ] Nhóm thống nhất danh sách yêu cầu và quy tắc nghiệp vụ
- [ ] Giảng viên duyệt ERD (`erd.puml`, `03_thiet_ke_csdl.md`)
- [ ] Giảng viên duyệt wireframe (chụp Preview 11 màn hình)
- [ ] Sơ đồ use case và tuần tự được đưa vào chương Phân tích thiết kế của báo cáo
