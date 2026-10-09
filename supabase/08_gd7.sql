-- =====================================================================
-- NutriSnap - 08_gd7.sql  (GĐ7A: thống kê khoảng ngày, nước uống, cân nặng)
-- Chạy SAU 01-07 trong SQL Editor. CHẠY LẠI NHIỀU LẦN ĐƯỢC (idempotent). Hoàn tác: cuối file.
-- Lý do từng thay đổi: docs/12_giai_doan_7a.md mục 12.1, 12.2.
--
-- Các hàm dưới đây GOM số liệu theo ngày ngay trong PostgreSQL (GROUP BY) rồi mới trả về,
-- thay vì kéo hàng nghìn dòng bữa ăn về Python: 1 năm dữ liệu chỉ còn 366 dòng.
-- SECURITY INVOKER (mặc định) + lọc auth.uid(): RLS vẫn áp dụng, người dùng chỉ thấy số của mình.
-- =====================================================================
begin;

-- ---------------------------------------------------------------------
-- 1. Hằng số "đạt mục tiêu" (admin chỉnh ở A13): ngày đạt khi calo đã ăn nằm trong
--    ±10% calo mục tiêu. Lý do 10%: sai số ước lượng khẩu phần / nhận diện AI thường 10–20%,
--    nên đòi khớp tuyệt đối là không thực tế; rộng hơn (±20%) thì "đạt" mất ý nghĩa.
-- ---------------------------------------------------------------------
insert into public.app_settings (key, value) values
  ('goal_tolerance_pct', '10')
on conflict (key) do nothing;

-- ---------------------------------------------------------------------
-- 2. stats_days: mỗi ngày (giờ địa phương p_tz) trong [p_from, p_to] một dòng:
--    tổng calo / macro (cộng meals.total_*, CÙNG nguồn với /stats/daily và /meals), số bữa,
--    nước đã uống, và MỤC TIÊU ÁP DỤNG CHO NGÀY ĐÓ.
--    Ngày không có bữa nào vẫn có dòng với meal_count = 0 -> backend đánh dấu logged = false.
--
--    Mục tiêu của ngày D = bản ghi goals MỚI NHẤT được tạo TRƯỚC khi ngày D kết thúc
--    (goals giữ lịch sử, đổi mục tiêu là thêm dòng mới). Ngày trước cả mục tiêu đầu tiên:
--    dùng mục tiêu đang hoạt động (giống /stats/daily GĐ6).
-- ---------------------------------------------------------------------
create or replace function public.stats_days(p_from date, p_to date, p_tz text default 'Asia/Ho_Chi_Minh')
returns table (
  day date, kcal numeric, protein numeric, carb numeric, fat numeric, meal_count int,
  water_ml int,
  goal_id bigint, goal_type text, goal_kcal numeric, goal_protein numeric, goal_carb numeric,
  goal_fat numeric, goal_water_ml int
)
language plpgsql
stable
set search_path = ''
as $$
#variable_conflict use_column
declare
  uid uuid := auth.uid();
begin
  if p_from is null or p_to is null or p_from > p_to then
    raise exception 'invalid range' using errcode = '22023';
  end if;
  if p_to - p_from > 366 then
    raise exception 'range too long' using errcode = '22023';
  end if;

  return query
  with days as (
    select d::date as day,
           (d::date::timestamp at time zone p_tz)       as day_start,   -- 00:00 giờ địa phương -> UTC
           ((d::date + 1)::timestamp at time zone p_tz) as day_end
    from generate_series(p_from, p_to, interval '1 day') as d
  ),
  m as (
    select (ml.eaten_at at time zone p_tz)::date as day,
           sum(ml.total_kcal) as kcal, sum(ml.total_protein) as protein,
           sum(ml.total_carb) as carb, sum(ml.total_fat) as fat, count(*)::int as n
    from public.meals ml
    where ml.user_id = uid
      and ml.eaten_at >= (p_from::timestamp at time zone p_tz)
      and ml.eaten_at <  ((p_to + 1)::timestamp at time zone p_tz)
    group by 1
  ),
  w as (
    select (wl.logged_at at time zone p_tz)::date as day, sum(wl.amount_ml)::int as ml
    from public.water_logs wl
    where wl.user_id = uid
      and wl.logged_at >= (p_from::timestamp at time zone p_tz)
      and wl.logged_at <  ((p_to + 1)::timestamp at time zone p_tz)
    group by 1
  )
  select d.day,
         coalesce(m.kcal, 0), coalesce(m.protein, 0), coalesce(m.carb, 0), coalesce(m.fat, 0),
         coalesce(m.n, 0), coalesce(w.ml, 0),
         g.id, g.goal_type, g.daily_kcal, g.protein_g, g.carb_g, g.fat_g, g.water_ml
  from days d
  left join m on m.day = d.day
  left join w on w.day = d.day
  left join lateral (
    select gl.id, gl.goal_type, gl.daily_kcal, gl.protein_g, gl.carb_g, gl.fat_g, gl.water_ml
    from public.goals gl
    where gl.user_id = uid and (gl.created_at < d.day_end or gl.is_active)
    order by (gl.created_at < d.day_end) desc, gl.created_at desc
    limit 1
  ) g on true
  order by d.day;
end;
$$;

-- ---------------------------------------------------------------------
-- 3. stats_top_foods: món ghi nhiều nhất trong khoảng ngày. Món trong CSDL gom theo food_id,
--    món nhập tay (không food_id) gom theo tên đã chuẩn hóa.
-- ---------------------------------------------------------------------
create or replace function public.stats_top_foods(p_from date, p_to date, p_tz text default 'Asia/Ho_Chi_Minh',
                                                  p_limit int default 5)
returns table (food_id bigint, name text, times int, days int, total_kcal numeric)
language sql
stable
set search_path = ''
as $$
  select max(mi.food_id) as food_id,
         (array_agg(mi.name_snapshot order by ml.eaten_at desc))[1] as name,   -- tên gần nhất
         count(*)::int as times,
         count(distinct (ml.eaten_at at time zone p_tz)::date)::int as days,
         sum(mi.kcal) as total_kcal
  from public.meal_items mi
  join public.meals ml on ml.id = mi.meal_id
  where ml.user_id = auth.uid()
    and ml.eaten_at >= (p_from::timestamp at time zone p_tz)
    and ml.eaten_at <  ((p_to + 1)::timestamp at time zone p_tz)
  group by coalesce(mi.food_id::text, 'manual:' || public.normalize_text(mi.name_snapshot))
  order by count(*) desc, sum(mi.kcal) desc
  limit least(greatest(coalesce(p_limit, 5), 1), 20);
$$;

-- ---------------------------------------------------------------------
-- 4. weight_days: cân nặng theo ngày cho biểu đồ = LẦN GHI CUỐI của mỗi ngày (vẫn lưu mọi lần ghi).
-- ---------------------------------------------------------------------
create or replace function public.weight_days(p_from date, p_to date, p_tz text default 'Asia/Ho_Chi_Minh')
returns table (day date, weight_kg numeric, entries int)
language sql
stable
set search_path = ''
as $$
  with x as (
    select (wl.logged_at at time zone p_tz)::date as day, wl.weight_kg, wl.logged_at,
           count(*) over (partition by (wl.logged_at at time zone p_tz)::date) as entries,
           row_number() over (partition by (wl.logged_at at time zone p_tz)::date
                              order by wl.logged_at desc, wl.id desc) as rn
    from public.weight_logs wl
    where wl.user_id = auth.uid()
      and wl.logged_at >= (p_from::timestamp at time zone p_tz)
      and wl.logged_at <  ((p_to + 1)::timestamp at time zone p_tz)
  )
  select day, weight_kg, entries::int from x where rn = 1 order by day;
$$;

revoke execute on function public.stats_days(date, date, text) from public, anon;
revoke execute on function public.stats_top_foods(date, date, text, int) from public, anon;
revoke execute on function public.weight_days(date, date, text) from public, anon;
grant execute on function public.stats_days(date, date, text) to authenticated, service_role;
grant execute on function public.stats_top_foods(date, date, text, int) to authenticated, service_role;
grant execute on function public.weight_days(date, date, text) to authenticated, service_role;

-- Index (đã có từ 01_schema.sql, ghi lại để chắc chắn khi chạy trên CSDL khác):
create index if not exists meals_user_eaten on public.meals(user_id, eaten_at desc);
create index if not exists water_logs_user_time on public.water_logs(user_id, logged_at desc);
create index if not exists weight_logs_user_time on public.weight_logs(user_id, logged_at desc);
create index if not exists goals_user_created on public.goals(user_id, created_at desc);

commit;

-- =====================================================================
-- HOÀN TÁC:
-- begin;
--   drop function if exists public.stats_days(date, date, text);
--   drop function if exists public.stats_top_foods(date, date, text, int);
--   drop function if exists public.weight_days(date, date, text);
--   delete from public.app_settings where key = 'goal_tolerance_pct';
-- commit;
-- (Không xóa index vì đã có từ 01_schema.sql.)
-- =====================================================================
