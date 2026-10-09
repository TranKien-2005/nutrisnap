-- =====================================================================
-- NutriSnap - 10_gd8_crisis.sql  (trước GĐ8B: mẫu trả lời khủng hoảng theo nhóm tuổi)
-- Chạy SAU 09_gd8.sql. CHẠY LẠI NHIỀU LẦN ĐƯỢC. Hoàn tác: cuối file.
--
-- app_settings.crisis_support đổi từ MỘT danh sách chung sang hai nhóm:
--   minor (dưới 18 tuổi): Tổng đài quốc gia bảo vệ trẻ em 111
--   adult: Cấp cứu 115 + hướng dẫn đến khoa cấp cứu bệnh viện gần nhất
-- Số đã xác minh trên trang chính thức (docs/14_giai_doan_8a.md mục 14.15). Đường dây tư vấn tâm lý CHƯA thêm vì
-- chưa xác minh được trên trang chính thức của đơn vị vận hành.
-- Chỉ ghi đè khi giá trị còn ở DẠNG CŨ (có khóa "lines", chưa có "adult"): không đè cấu hình admin đã sửa theo dạng mới.
-- Backend vẫn chạy đúng nếu chưa chạy file này (dạng cũ bị bỏ qua, dùng mặc định trong code).
-- =====================================================================
begin;

insert into public.app_settings (key, value) values ('crisis_support', '{}')
on conflict (key) do nothing;

update public.app_settings
set value = '{
  "adult": {
    "lines": [{"name": "Cấp cứu y tế", "number": "115", "note": "24/24"}],
    "steps": "Nếu bạn đang gặp nguy hiểm hoặc nghĩ mình có thể làm hại bản thân, hãy gọi 115 hoặc đến ngay khoa cấp cứu của bệnh viện gần nhất.",
    "extra": "Hãy nói ngay với một người thân hoặc bạn bè bạn tin tưởng, và nhờ họ ở bên bạn lúc này."
  },
  "minor": {
    "lines": [{"name": "Tổng đài quốc gia bảo vệ trẻ em", "number": "111", "note": "miễn phí, 24/24"}],
    "steps": "Bạn hãy gọi ngay Tổng đài 111 để được lắng nghe và hỗ trợ.",
    "extra": "Hãy nói với bố mẹ, thầy cô hoặc một người lớn bạn tin tưởng. Nếu đang gặp nguy hiểm ngay lúc này, hãy nhờ người lớn gọi 115."
  }
}'::jsonb
where key = 'crisis_support' and not (value ? 'adult');

commit;

-- =====================================================================
-- HOÀN TÁC (về dạng cũ của 09_gd8.sql):
-- update public.app_settings set value = '{"lines": [
--     {"name": "Cấp cứu y tế", "number": "115", "note": "khi có nguy hiểm đến tính mạng, 24/7"},
--     {"name": "Tổng đài quốc gia bảo vệ trẻ em", "number": "111", "note": "miễn phí, 24/7, cho người dưới 18 tuổi"}],
--   "extra": "Bạn cũng có thể đến cơ sở y tế gần nhất, hoặc nói ngay với một người thân bạn tin tưởng."}'::jsonb
-- where key = 'crisis_support';
-- =====================================================================
