-- =====================================================================
-- NutriSnap - Kiểm thử RLS (chạy SAU 01, 02, 03) trong Supabase SQL Editor.
-- Tạo 2 người dùng thử A, B; đóng vai từng người (role authenticated + JWT giả lập)
-- để chứng minh A không đọc / sửa / xóa được dữ liệu và ảnh của B.
-- Kết quả: thông báo lỗi CÓ CHỦ ĐÍCH "KET QUA RLS: x/y PASS", phần DETAIL liệt kê
-- từng phép thử. Lỗi này làm Postgres ROLLBACK, nên không còn dữ liệu thử nào sót lại.
-- =====================================================================

begin;

-- ---------- Bảng ghi kết quả + hàm ghi (tạo bằng postgres) ----------
create temp table rls_results (
  stt serial, phep_thu text, ket_qua text, chi_tiet text
) on commit preserve rows;
grant all on rls_results to authenticated, anon;
grant usage on sequence rls_results_stt_seq to authenticated, anon;

create function pg_temp.ok(name text, passed boolean, detail text default null)
returns void language sql as $$
  insert into rls_results (phep_thu, ket_qua, chi_tiet)
  values (name, case when passed then 'PASS' else 'FAIL' end, detail);
$$;

-- Đóng vai một người dùng: giống hệt cách PostgREST làm khi nhận JWT
create function pg_temp.login_as(uid uuid) returns void language sql as $$
  select set_config('request.jwt.claims',
                    json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

-- ---------- Dữ liệu thử (tạo bằng postgres, bỏ qua RLS) ----------
insert into auth.users (id, email, aud, role, raw_user_meta_data) values
  ('aaaaaaaa-0000-0000-0000-00000000000a', 'a@rls-test.local', 'authenticated', 'authenticated',
   '{"display_name":"Nguoi A","accepted_terms":"true"}'),
  ('bbbbbbbb-0000-0000-0000-00000000000b', 'b@rls-test.local', 'authenticated', 'authenticated',
   '{"display_name":"Nguoi B"}');

select pg_temp.ok('Trigger tự tạo profiles khi có user mới',
  (select count(*) from public.profiles
   where id in ('aaaaaaaa-0000-0000-0000-00000000000a','bbbbbbbb-0000-0000-0000-00000000000b')) = 2);
select pg_temp.ok('Trigger lưu consent_terms_at khi accepted_terms = true',
  (select consent_terms_at is not null from public.profiles where id = 'aaaaaaaa-0000-0000-0000-00000000000a')
  and (select consent_terms_at is null from public.profiles where id = 'bbbbbbbb-0000-0000-0000-00000000000b'));

-- Món chung + món riêng của B
insert into public.foods (name_vi, name_en, kcal_100g, protein_100g, carb_100g, fat_100g, source,
                          code, source_ref)   -- code, source_ref: thêm ở GĐ3 (05_foods_gd3.sql)
values ('Phở bò (rls-test)', 'Beef pho test', 110, 6, 15, 3, 'VN_FCT', 'rls-test-pho-bo', 'rls-test');
insert into public.foods (name_vi, kcal_100g, source, owner_id, created_by, status)
values ('Món riêng của B (rls-test)', 200, 'custom',
        'bbbbbbbb-0000-0000-0000-00000000000b', 'bbbbbbbb-0000-0000-0000-00000000000b', 'approved');

-- Bữa ăn, nước, chat, ticket của B
insert into public.meals (user_id, meal_type, eaten_at, source, image_path)
values ('bbbbbbbb-0000-0000-0000-00000000000b', 'lunch', now(), 'ai',
        'bbbbbbbb-0000-0000-0000-00000000000b/2026/10/b.jpg');
insert into public.meal_items (meal_id, name_snapshot, grams, kcal)
select id, 'Cơm tấm', 350, 600 from public.meals where user_id = 'bbbbbbbb-0000-0000-0000-00000000000b';
insert into public.water_logs (user_id, amount_ml) values ('bbbbbbbb-0000-0000-0000-00000000000b', 500);
insert into public.chat_messages (user_id, role, content) values ('bbbbbbbb-0000-0000-0000-00000000000b', 'user', 'bí mật của B');
insert into public.goals (user_id, goal_type, daily_kcal) values ('bbbbbbbb-0000-0000-0000-00000000000b', 'lose', 1800);

-- Ghi nhớ id bữa ăn của B để thử tấn công đoán id
select set_config('rls_test.b_meal_id',
  (select id::text from public.meals where user_id = 'bbbbbbbb-0000-0000-0000-00000000000b'), true);

-- Ảnh của B trong Storage (bản ghi metadata)
insert into storage.objects (bucket_id, name, owner)
values ('meal-images', 'bbbbbbbb-0000-0000-0000-00000000000b/2026/10/b.jpg',
        'bbbbbbbb-0000-0000-0000-00000000000b');

-- =====================================================================
-- ĐÓNG VAI NGƯỜI DÙNG A
-- =====================================================================
set local role authenticated;
select pg_temp.login_as('aaaaaaaa-0000-0000-0000-00000000000a');

select pg_temp.ok('A chỉ thấy đúng 1 profile (của mình)',
  (select count(*) from public.profiles) = 1
  and (select id from public.profiles) = 'aaaaaaaa-0000-0000-0000-00000000000a');
select pg_temp.ok('A không đọc được bữa ăn của B',
  (select count(*) from public.meals) = 0);
select pg_temp.ok('A không đọc được món trong bữa của B',
  (select count(*) from public.meal_items) = 0);
select pg_temp.ok('A không đọc được nước uống, chat, mục tiêu của B',
  (select count(*) from public.water_logs) = 0
  and (select count(*) from public.chat_messages) = 0
  and (select count(*) from public.goals) = 0);
select pg_temp.ok('A thấy món chung, không thấy món riêng của B',
  exists (select 1 from public.foods where name_vi = 'Phở bò (rls-test)')
  and not exists (select 1 from public.foods where name_vi like 'Món riêng của B%'));
select pg_temp.ok('Tìm không dấu "pho bo" ra "Phở bò"',
  exists (select 1 from public.search_foods('pho bo') where name_vi = 'Phở bò (rls-test)'));
select pg_temp.ok('search_foods không trả món riêng của B',
  not exists (select 1 from public.search_foods('mon rieng cua b')));

-- Sửa / xóa dữ liệu của B: câu lệnh chạy nhưng 0 dòng bị ảnh hưởng
do $$
declare n int;
begin
  update public.meals set note = 'A sửa' where user_id = 'bbbbbbbb-0000-0000-0000-00000000000b';
  get diagnostics n = row_count;
  perform pg_temp.ok('A không sửa được bữa ăn của B', n = 0, n || ' dòng bị sửa');

  delete from public.meals where user_id = 'bbbbbbbb-0000-0000-0000-00000000000b';
  get diagnostics n = row_count;
  perform pg_temp.ok('A không xóa được bữa ăn của B', n = 0, n || ' dòng bị xóa');

  delete from public.chat_messages;
  get diagnostics n = row_count;
  perform pg_temp.ok('A không xóa được chat của B', n = 0, n || ' dòng bị xóa');

  update public.profiles set display_name = 'hack' where id = 'bbbbbbbb-0000-0000-0000-00000000000b';
  get diagnostics n = row_count;
  perform pg_temp.ok('A không sửa được hồ sơ của B', n = 0, n || ' dòng bị sửa');
end $$;

-- Ghi dữ liệu mạo danh B: phải bị từ chối (lỗi)
do $$
begin
  begin
    insert into public.meals (user_id, meal_type, eaten_at, source)
    values ('bbbbbbbb-0000-0000-0000-00000000000b', 'dinner', now(), 'manual');
    perform pg_temp.ok('A không tạo được bữa ăn đứng tên B', false, 'insert thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không tạo được bữa ăn đứng tên B', true, sqlerrm);
  end;

  begin
    -- id bữa ăn của B (A không SELECT được, giả sử đoán được id)
    insert into public.meal_items (meal_id, name_snapshot, grams)
    values (current_setting('rls_test.b_meal_id')::bigint, 'chèn trộm', 100);
    perform pg_temp.ok('A không chèn được món vào bữa của B', false, 'insert thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không chèn được món vào bữa của B', true, sqlerrm);
  end;

  begin
    update public.profiles set role = 'super_admin' where id = 'aaaaaaaa-0000-0000-0000-00000000000a';
    perform pg_temp.ok('A không tự nâng quyền thành admin', false, 'update thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không tự nâng quyền thành admin', true, sqlerrm);
  end;

  begin
    update public.profiles set is_locked = false where id = 'aaaaaaaa-0000-0000-0000-00000000000a';
    perform pg_temp.ok('A không tự mở khóa tài khoản', false, 'update thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không tự mở khóa tài khoản', true, sqlerrm);
  end;

  begin
    insert into public.foods (name_vi, kcal_100g, source, owner_id, created_by, status)
    values ('Món chung giả', 100, 'custom', null, 'aaaaaaaa-0000-0000-0000-00000000000a', 'approved');
    perform pg_temp.ok('A không tạo được món chung (owner_id null)', false, 'insert thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không tạo được món chung (owner_id null)', true, sqlerrm);
  end;

  begin
    insert into public.meals (user_id, meal_type, eaten_at, source, image_path)
    values ('aaaaaaaa-0000-0000-0000-00000000000a', 'lunch', now(), 'ai',
            'bbbbbbbb-0000-0000-0000-00000000000b/2026/10/b.jpg');
    perform pg_temp.ok('A không gắn ảnh của B vào bữa ăn của mình', false, 'insert thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không gắn ảnh của B vào bữa ăn của mình', true, sqlerrm);
  end;

  begin
    perform count(*) from public.audit_logs;
    perform pg_temp.ok('A không đọc được audit_logs', false, 'select thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không đọc được audit_logs', true, sqlerrm);
  end;

  begin
    perform count(*) from public.app_settings;
    perform pg_temp.ok('A không đọc được app_settings', false, 'select thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không đọc được app_settings', true, sqlerrm);
  end;

  begin
    insert into public.chat_messages (user_id, role, content)
    values ('aaaaaaaa-0000-0000-0000-00000000000a', 'assistant', 'câu trả lời giả của chatbot');
    perform pg_temp.ok('A không tự tạo được tin nhắn chatbot', false, 'insert thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không tự tạo được tin nhắn chatbot', true, sqlerrm);
  end;
end $$;

-- Thao tác hợp lệ trên dữ liệu của chính mình + trigger tự tính tổng
do $$
declare m_id bigint; total numeric;
begin
  insert into public.meals (user_id, meal_type, eaten_at, source)
  values ('aaaaaaaa-0000-0000-0000-00000000000a', 'breakfast', now(), 'manual')
  returning id into m_id;
  insert into public.meal_items (meal_id, name_snapshot, grams, kcal, protein)
  values (m_id, 'Bánh mì', 120, 300, 10), (m_id, 'Sữa', 200, 130, 6);
  select total_kcal into total from public.meals where id = m_id;
  perform pg_temp.ok('A tạo được bữa ăn của mình, tổng kcal tự tính = 430', total = 430, 'total = ' || total);

  delete from public.meal_items where meal_id = m_id and name_snapshot = 'Sữa';
  select total_kcal into total from public.meals where id = m_id;
  perform pg_temp.ok('Xóa món thì tổng kcal tự cập nhật = 300', total = 300, 'total = ' || total);

  begin
    update public.meals set total_kcal = 0 where id = m_id;
    perform pg_temp.ok('A không sửa tay được total_kcal', false, 'update thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không sửa tay được total_kcal', true, sqlerrm);
  end;
end $$;

-- RLS không được chặn nhầm thao tác HỢP LỆ của A
do $$
declare n int;
begin
  update public.profiles set display_name = 'A mới', height_cm = 170, weight_kg = 65
  where id = 'aaaaaaaa-0000-0000-0000-00000000000a';
  get diagnostics n = row_count;
  perform pg_temp.ok('A sửa được hồ sơ của mình (cột được phép)', n = 1, n || ' dòng');

  insert into public.goals (user_id, goal_type, daily_kcal)
  values ('aaaaaaaa-0000-0000-0000-00000000000a', 'lose', 1918);
  perform pg_temp.ok('A đặt được mục tiêu của mình',
    (select count(*) from public.goals) = 1);

  insert into public.foods (name_vi, kcal_100g, source, owner_id, created_by, status)
  values ('Chè đậu xanh nhà làm', 150, 'custom',
          'aaaaaaaa-0000-0000-0000-00000000000a', 'aaaaaaaa-0000-0000-0000-00000000000a', 'pending');
  perform pg_temp.ok('A tạo được món đề xuất; alias tự sinh, tìm "che dau xanh" ra món',
    exists (select 1 from public.search_foods('che dau xanh') where name_vi = 'Chè đậu xanh nhà làm'));
end $$;

-- Storage: A không thấy / không ghi được vào thư mục của B, ghi được vào thư mục mình
select pg_temp.ok('A không thấy ảnh của B trong Storage',
  (select count(*) from storage.objects where bucket_id = 'meal-images') = 0);
do $$
begin
  begin
    insert into storage.objects (bucket_id, name, owner)
    values ('meal-images', 'bbbbbbbb-0000-0000-0000-00000000000b/2026/10/hack.jpg',
            'aaaaaaaa-0000-0000-0000-00000000000a');
    perform pg_temp.ok('A không upload được vào thư mục của B', false, 'insert thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('A không upload được vào thư mục của B', true, sqlerrm);
  end;

  insert into storage.objects (bucket_id, name, owner)
  values ('meal-images', 'aaaaaaaa-0000-0000-0000-00000000000a/2026/10/a.jpg',
          'aaaaaaaa-0000-0000-0000-00000000000a');
  perform pg_temp.ok('A upload được vào thư mục của mình',
    exists (select 1 from storage.objects where name like 'aaaaaaaa-%'));
end $$;

-- =====================================================================
-- NGƯỜI DÙNG B BỊ KHÓA: không đọc được dữ liệu của chính mình nữa
-- =====================================================================
reset role;
update public.profiles set is_locked = true, locked_reason = 'kiểm thử'
where id = 'bbbbbbbb-0000-0000-0000-00000000000b';
set local role authenticated;
select pg_temp.login_as('bbbbbbbb-0000-0000-0000-00000000000b');
select pg_temp.ok('B bị khóa thì không đọc được bữa ăn của mình',
  (select count(*) from public.meals) = 0);

-- =====================================================================
-- CHƯA ĐĂNG NHẬP (anon): không đọc được gì
-- =====================================================================
set local role anon;
select set_config('request.jwt.claims', '{"role":"anon"}', true);
do $$
begin
  begin
    perform count(*) from public.profiles;
    perform pg_temp.ok('Khách (anon) không đọc được profiles', false, 'select thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('Khách (anon) không đọc được profiles', true, sqlerrm);
  end;
  begin
    perform count(*) from public.foods;
    perform pg_temp.ok('Khách (anon) không đọc được foods', false, 'select thành công');
  exception when insufficient_privilege then
    perform pg_temp.ok('Khách (anon) không đọc được foods', true, sqlerrm);
  end;
end $$;

-- =====================================================================
-- audit_logs không sửa / xóa được, kể cả bằng postgres
-- =====================================================================
reset role;
insert into public.audit_logs (action, entity) values ('rls-test', 'test');
do $$
begin
  begin
    delete from public.audit_logs where action = 'rls-test';
    perform pg_temp.ok('Không xóa được audit_logs (kể cả quyền cao nhất)', false, 'delete thành công');
  exception when raise_exception then
    perform pg_temp.ok('Không xóa được audit_logs (kể cả quyền cao nhất)', true, sqlerrm);
  end;
end $$;

-- ---------- Kết quả ----------
-- Chạy bằng psql: câu SELECT dưới đây in bảng kết quả.
select stt, phep_thu, ket_qua, chi_tiet from rls_results order by stt;

-- SQL Editor của Supabase chỉ hiện kết quả câu lệnh CUỐI, và dữ liệu thử phải được
-- hủy (audit_logs không xóa được). Vì vậy câu cuối CỐ Ý báo lỗi: Postgres tự ROLLBACK
-- toàn bộ, còn thông báo lỗi chứa kết quả. Đọc dòng "KET QUA RLS: x/y PASS".
do $$
declare
  total int; passed int; lines text;
begin
  select count(*), count(*) filter (where ket_qua = 'PASS'),
         string_agg(lpad(stt::text, 2) || '. [' || ket_qua || '] ' || phep_thu, E'
' order by stt)
  into total, passed, lines
  from rls_results;
  raise exception 'KET QUA RLS: %/% PASS% (loi co y de huy du lieu thu)',
    passed, total, case when passed = total then '' else ' - CO PHEP THU FAIL!' end
    using detail = lines;
end $$;

rollback;  -- chỉ có tác dụng khi chạy bằng psql với ON_ERROR_STOP tắt
