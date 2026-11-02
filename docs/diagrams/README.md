# Sơ đồ hệ thống NutriSnap

Cập nhật 03/11/2026 theo mã nguồn tại commit `7fe4b46` (app Android, `backend/app`, `supabase/01`–`14`). Nguồn PlantUML nằm trong thư mục này, ảnh xuất ở [`../images/diagrams/`](../images/diagrams/) (PNG và SVG cùng tên).

**Phạm vi đối chiếu:** sơ đồ dữ liệu theo SQL trong repo, chưa đối chiếu database đang chạy (migration 14 trên production chưa xác minh đầy đủ, xem `supabase/tests/support_migration_check.sql`). Phân quyền theo `ROLE_PERMISSIONS` (`backend/app/services/admin_service.py`) và `admin_has_permission` (`supabase/14_support.sql`). Điều hướng theo các lời gọi `startActivity` trong `app/src/main/java`.

**Không vẽ như đã có:** website quản trị (không tồn tại — Quản trị nằm trong app), mô hình dự phòng Hugging Face (GĐ11 đã bỏ), offline/Room, mã vạch, giọng nói, FCM, bài viết/FAQ (A09), gửi thông báo thủ công (A10).

## Cách render

```powershell
# Java có sẵn trong Android Studio (JBR); plantuml.jar 1.2024.7 từ Maven Central, đặt ngoài repo
& "$env:JAVA_HOME\bin\java" -jar D:\tools\plantuml\plantuml.jar -charset UTF-8 -tpng -o ..\images\diagrams [a-e][0-9]*.puml
& "$env:JAVA_HOME\bin\java" -jar D:\tools\plantuml\plantuml.jar -charset UTF-8 -tsvg -o ..\images\diagrams [a-e][0-9]*.puml
```

Sơ đồ dạng thành phần, use case, ERD, trạng thái dùng `!pragma layout smetana` nên không cần cài Graphviz. Kiểu dùng chung: [`_style.iuml`](_style.iuml).

## Danh mục (30 sơ đồ)

| Mã | Sơ đồ | Mục đích | Nguồn | Ảnh |
|---|---|---|---|---|
| A1 | Ngữ cảnh | Người dùng, 3 vai trò admin, Supabase, Gemini, email | [a1_ngu_canh.puml](a1_ngu_canh.puml) | [PNG](../images/diagrams/a1_ngu_canh.png) · [SVG](../images/diagrams/a1_ngu_canh.svg) |
| A2 | Kiến trúc hệ thống | App, FastAPI, Supabase Auth/DB/Storage, Gemini | [a2_kien_truc_he_thong.puml](a2_kien_truc_he_thong.puml) | [PNG](../images/diagrams/a2_kien_truc_he_thong.png) · [SVG](../images/diagrams/a2_kien_truc_he_thong.svg) |
| A3 | Kiến trúc phần mềm | UI → ViewModel → Repository → API; routes/schemas/services/core | [a3_kien_truc_phan_mem.puml](a3_kien_truc_phan_mem.puml) | [PNG](../images/diagrams/a3_kien_truc_phan_mem.png) · [SVG](../images/diagrams/a3_kien_truc_phan_mem.svg) |
| A4 | Triển khai | Thiết bị, Render, Supabase, Gemini, GitHub | [a4_trien_khai.puml](a4_trien_khai.puml) | [PNG](../images/diagrams/a4_trien_khai.png) · [SVG](../images/diagrams/a4_trien_khai.svg) |
| A5 | Điều hướng người dùng | Xác thực, 4 tab, ghi bữa | [a5_dieu_huong_nguoi_dung.puml](a5_dieu_huong_nguoi_dung.puml) | [PNG](../images/diagrams/a5_dieu_huong_nguoi_dung.png) · [SVG](../images/diagrams/a5_dieu_huong_nguoi_dung.svg) |
| A6 | Điều hướng quản trị | Tab và mục "Thêm" theo vai trò | [a6_dieu_huong_quan_tri.puml](a6_dieu_huong_quan_tri.puml) | [PNG](../images/diagrams/a6_dieu_huong_quan_tri.png) · [SVG](../images/diagrams/a6_dieu_huong_quan_tri.svg) |
| B1 | Use case tổng quát | Nhóm chức năng theo tác nhân | [b1_usecase_tong_quat.puml](b1_usecase_tong_quat.puml) | [PNG](../images/diagrams/b1_usecase_tong_quat.png) · [SVG](../images/diagrams/b1_usecase_tong_quat.svg) |
| B2 | Use case người dùng | U01–U22, include/extend đồng ý AI, món chưa khớp | [b2_usecase_nguoi_dung.puml](b2_usecase_nguoi_dung.puml) | [PNG](../images/diagrams/b2_usecase_nguoi_dung.png) · [SVG](../images/diagrams/b2_usecase_nguoi_dung.svg) |
| B3 | Use case quản trị | Quyền từng vai trò (mã quyền) | [b3_usecase_quan_tri.puml](b3_usecase_quan_tri.puml) | [PNG](../images/diagrams/b3_usecase_quan_tri.png) · [SVG](../images/diagrams/b3_usecase_quan_tri.svg) |
| C1 | ERD tổng quan | 28 bảng (gồm auth.users), quan hệ và lực lượng | [c1_erd_tong_quan.puml](c1_erd_tong_quan.puml) | [PNG](../images/diagrams/c1_erd_tong_quan.png) · [SVG](../images/diagrams/c1_erd_tong_quan.svg) |
| C2 | ERD tài khoản | profiles, goals, ai_consents, nước, cân nặng | [c2_erd_tai_khoan.puml](c2_erd_tai_khoan.puml) | [PNG](../images/diagrams/c2_erd_tai_khoan.png) · [SVG](../images/diagrams/c2_erd_tai_khoan.svg) |
| C3 | ERD món, bữa ăn | foods, alias, khẩu phần, meals, meal_items | [c3_erd_mon_bua_an.puml](c3_erd_mon_bua_an.puml) | [PNG](../images/diagrams/c3_erd_mon_bua_an.png) · [SVG](../images/diagrams/c3_erd_mon_bua_an.svg) |
| C4 | ERD AI | ai_requests, ai_feedback, chat, nhận xét, thực đơn | [c4_erd_ai.puml](c4_erd_ai.puml) | [PNG](../images/diagrams/c4_erd_ai.png) · [SVG](../images/diagrams/c4_erd_ai.svg) |
| C5 | ERD quản trị, hỗ trợ | support_tickets, support_messages, thông báo, audit | [c5_erd_quan_tri_ho_tro.puml](c5_erd_quan_tri_ho_tro.puml) | [PNG](../images/diagrams/c5_erd_quan_tri_ho_tro.png) · [SVG](../images/diagrams/c5_erd_quan_tri_ho_tro.svg) |
| D01 | Tuần tự: xác thực | Đăng ký, đăng nhập, làm mới phiên | [d01_seq_xac_thuc.puml](d01_seq_xac_thuc.puml) | [PNG](../images/diagrams/d01_seq_xac_thuc.png) · [SVG](../images/diagrams/d01_seq_xac_thuc.svg) |
| D02 | Tuần tự: hồ sơ, mục tiêu | BR04–BR11, kiểm tra lại ở server | [d02_seq_ho_so_muc_tieu.puml](d02_seq_ho_so_muc_tieu.puml) | [PNG](../images/diagrams/d02_seq_ho_so_muc_tieu.png) · [SVG](../images/diagrams/d02_seq_ho_so_muc_tieu.svg) |
| D03 | Tuần tự: nhận diện, lưu bữa | Đồng ý, hạn mức, Gemini, khớp món, BR12–BR16 | [d03_seq_nhan_dien_luu_bua.puml](d03_seq_nhan_dien_luu_bua.puml) | [PNG](../images/diagrams/d03_seq_nhan_dien_luu_bua.png) · [SVG](../images/diagrams/d03_seq_nhan_dien_luu_bua.svg) |
| D04 | Tuần tự: sửa/xóa bữa, thống kê | Thêm tay, sửa, sao chép, xóa, stats_days | [d04_seq_sua_xoa_bua_thong_ke.puml](d04_seq_sua_xoa_bua_thong_ke.puml) | [PNG](../images/diagrams/d04_seq_sua_xoa_bua_thong_ke.png) · [SVG](../images/diagrams/d04_seq_sua_xoa_bua_thong_ke.svg) |
| D05 | Tuần tự: chatbot | Đồng ý, hạn mức, khủng hoảng, ngữ cảnh, lịch sử | [d05_seq_chatbot.puml](d05_seq_chatbot.puml) | [PNG](../images/diagrams/d05_seq_chatbot.png) · [SVG](../images/diagrams/d05_seq_chatbot.svg) |
| D06 | Tuần tự: thực đơn | Gợi ý, đổi món, thêm vào nhật ký | [d06_seq_thuc_don.puml](d06_seq_thuc_don.puml) | [PNG](../images/diagrams/d06_seq_thuc_don.png) · [SVG](../images/diagrams/d06_seq_thuc_don.svg) |
| D07 | Tuần tự: vào quản trị | Kiểm quyền, TOTP (aal2) | [d07_seq_vao_quan_tri.puml](d07_seq_vao_quan_tri.puml) | [PNG](../images/diagrams/d07_seq_vao_quan_tri.png) · [SVG](../images/diagrams/d07_seq_vao_quan_tri.svg) |
| D08 | Tuần tự: nhập CSV | Xem trước, token ký, idempotency | [d08_seq_nhap_csv.puml](d08_seq_nhap_csv.puml) | [PNG](../images/diagrams/d08_seq_nhap_csv.png) · [SVG](../images/diagrams/d08_seq_nhap_csv.svg) |
| D09 | Tuần tự: đề xuất món | Gửi, duyệt, từ chối, gộp, thông báo | [d09_seq_duyet_de_xuat.puml](d09_seq_duyet_de_xuat.puml) | [PNG](../images/diagrams/d09_seq_duyet_de_xuat.png) · [SVG](../images/diagrams/d09_seq_duyet_de_xuat.svg) |
| D10 | Tuần tự: hỗ trợ | Yêu cầu, trả lời, thông báo, đóng/mở lại | [d10_seq_ho_tro.puml](d10_seq_ho_tro.puml) | [PNG](../images/diagrams/d10_seq_ho_tro.png) · [SVG](../images/diagrams/d10_seq_ho_tro.svg) |
| D11 | Tuần tự: ảnh đại diện | Cắt ảnh, bỏ EXIF, Storage avatars | [d11_seq_anh_dai_dien.puml](d11_seq_anh_dai_dien.puml) | [PNG](../images/diagrams/d11_seq_anh_dai_dien.png) · [SVG](../images/diagrams/d11_seq_anh_dai_dien.svg) |
| D12 | Tuần tự: xuất, xóa tài khoản | Thứ tự xóa an toàn | [d12_seq_xuat_xoa_tai_khoan.puml](d12_seq_xuat_xoa_tai_khoan.puml) | [PNG](../images/diagrams/d12_seq_xuat_xoa_tai_khoan.png) · [SVG](../images/diagrams/d12_seq_xuat_xoa_tai_khoan.svg) |
| E1 | Hoạt động: nhận diện | Nhánh lỗi, món chưa khớp | [e1_hd_nhan_dien.puml](e1_hd_nhan_dien.puml) | [PNG](../images/diagrams/e1_hd_nhan_dien.png) · [SVG](../images/diagrams/e1_hd_nhan_dien.svg) |
| E2 | Hoạt động: duyệt đề xuất | Duyệt / từ chối / gộp | [e2_hd_duyet_de_xuat.puml](e2_hd_duyet_de_xuat.puml) | [PNG](../images/diagrams/e2_hd_duyet_de_xuat.png) · [SVG](../images/diagrams/e2_hd_duyet_de_xuat.svg) |
| E3 | Trạng thái: yêu cầu hỗ trợ | open, in_progress, done và chuyển trạng thái | [e3_tt_yeu_cau_ho_tro.puml](e3_tt_yeu_cau_ho_tro.puml) | [PNG](../images/diagrams/e3_tt_yeu_cau_ho_tro.png) · [SVG](../images/diagrams/e3_tt_yeu_cau_ho_tro.svg) |
| E4 | Hoạt động: kiểm quyền admin | Thứ tự kiểm tra cho mọi API /admin | [e4_hd_kiem_quyen_admin.puml](e4_hd_kiem_quyen_admin.puml) | [PNG](../images/diagrams/e4_hd_kiem_quyen_admin.png) · [SVG](../images/diagrams/e4_hd_kiem_quyen_admin.svg) |

## Sơ đồ cũ (bản lịch sử, giữ nguyên)

Các file sau là bản GĐ1 (thiết kế ban đầu), vẫn được tài liệu 02–04 và `docs/README.md` tham chiếu nên không xóa. Chúng **lỗi thời** ở các điểm: web admin, mô hình dự phòng HF, Room/offline, `TokenManager` (nay là `TokenStore` + `TokenAuthenticator`), ERD thiếu các bảng từ migration 07–14 (support_messages, menu_plans, ai_consents, ai_operations, admin_*). Dùng bộ A–E ở trên cho bản cuối.

| File cũ | Thay bằng |
|---|---|
| `usecase_tong_quat.puml`, `usecase_nguoi_dung.puml`, `usecase_admin.puml` | B1, B2, B3 |
| `kien_truc.puml` | A2, A3, A4 |
| `dieu_huong_man_hinh.puml` | A5, A6 |
| `erd.puml` | C1–C5 |
| `seq_u01_u02_xac_thuc.puml`, `seq_u06_u07_chup_anh.puml`, `seq_u15_chatbot.puml` | D01, D03, D05 |
