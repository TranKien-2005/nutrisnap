-- =====================================================================
-- NutriSnap - 06_foods_recipe.sql  (GĐ3, chạy SAU 05_foods_gd3.sql, chạy 1 lần)
-- 1. Thêm nguồn 'recipe': món tính dinh dưỡng từ công thức (data/foods/recipes.csv)
-- 2. Nới giới hạn kcal_100g từ 900 lên 920: chất béo nguyên chất (dầu, mỡ heo) có
--    khoảng 9,02 kcal/g, USDA ghi mỡ heo = 902 kcal/100 g, vượt giới hạn cũ.
-- =====================================================================
begin;

alter table public.foods drop constraint if exists foods_source_check;
alter table public.foods add constraint foods_source_check
  check (source in ('VN_FCT', 'USDA', 'custom', 'recipe'));

alter table public.foods drop constraint if exists foods_kcal_100g_check;
alter table public.foods add constraint foods_kcal_100g_check
  check (kcal_100g between 0 and 920);

commit;
