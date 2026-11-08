-- Hoàn tác 15_community.sql. XÓA TOÀN BỘ dữ liệu cộng đồng. Ảnh trong bucket community-images phải xóa trước
-- bằng Dashboard/Storage API (storage.objects không cho xóa trực tiếp bằng SQL).
begin;
drop function if exists public.admin_execute_community(uuid,text,jsonb,text);
drop function if exists public.community_user(text,jsonb);
drop function if exists public.community_purge();
drop function if exists public.community_job_failed(bigint,text);
drop function if exists public.community_apply(bigint,jsonb);
drop function if exists public.community_job_input(bigint);
drop function if exists public.community_claim_jobs(int);
drop function if exists public.community_resolve_comment(bigint,text,text,boolean);
drop function if exists public.community_resolve_version(bigint,text,text,boolean);
drop function if exists public.community_orphans(bigint,text[]);
drop function if exists public.community_card(public.community_posts,uuid);
drop function if exists public.community_last_ai(text,bigint);
drop function if exists public.community_snippet(text);
drop function if exists public.community_notify(uuid,text,text);
drop function if exists public.community_blocked(uuid,uuid);
drop function if exists public.community_restricted(uuid,text);
drop function if exists public.community_err(int,text,text);
drop table if exists public.community_actions, public.community_moderation_results, public.community_moderation_jobs,
  public.community_appeals, public.community_restrictions, public.community_reports, public.community_blocks,
  public.community_saves, public.community_likes, public.community_comments, public.community_post_versions,
  public.community_posts, public.community_members, public.community_topics cascade;
drop function if exists public.community_like_count();
drop function if exists public.community_comment_count();
delete from public.app_settings where key = 'community_rules';
delete from storage.buckets where id = 'community-images'
  and not exists (select 1 from storage.objects where bucket_id = 'community-images');

create or replace function public.admin_has_permission(p_role text,p_permission text)
returns boolean language sql immutable set search_path='' as $$
 select case
 when p_role='super_admin' then p_permission=any(array['admin.me','stats.read','users.read','users.lock',
   'users.reset_password','users.role','foods.read','foods.write','foods.import','foods.export','audit.read',
   'suggestions.review','feedback.review','feedback.export','ai.read','chat.reported','settings.write','reports.read',
   'tickets.manage'])
 when p_role='support' then p_permission=any(array['admin.me','stats.read','users.read','users.lock','users.reset_password',
   'tickets.manage'])
 when p_role='content_admin' then p_permission=any(array['admin.me','stats.read','foods.read','foods.write','foods.import','foods.export',
   'suggestions.review','feedback.review','feedback.export'])
 else false end;
$$;
commit;
