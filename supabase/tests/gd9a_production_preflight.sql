-- GĐ9A: kiểm tra điều kiện triển khai bằng metadata, dùng được trên production.
-- Chỉ SELECT; không thay đổi vai trò, dữ liệu, RLS hoặc cấu hình.
-- Kết quả này không thay thế test live trên project test riêng.
select 'table.' || name as check_name,
       (to_regclass('public.' || name) is not null)::text as result
from (values ('profiles'), ('audit_logs'), ('app_settings'), ('foods'),
             ('food_aliases'), ('ai_consents'), ('ai_operations')) required(name)
union all
select 'function.normalize_text',
       (to_regprocedure('public.normalize_text(text)') is not null)::text
union all
select 'function.similarity',
       (to_regprocedure('extensions.similarity(text,text)') is not null)::text
union all
select 'index.foods_public_name_unique',
       exists(select 1 from pg_index i
              where i.indexrelid=to_regclass('public.foods_public_name_unique')
                and i.indisunique and i.indisvalid)::text
union all
select 'bucket.food-images.public',
       coalesce((select public::text from storage.buckets where id='food-images'), 'missing')
union all
select 'rls.' || c.relname, c.relrowsecurity::text
from pg_class c join pg_namespace n on n.oid=c.relnamespace
where n.nspname='public' and c.relname in ('profiles','ai_consents','ai_operations')
order by check_name;
