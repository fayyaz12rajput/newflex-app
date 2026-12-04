-- New Flex v1.3 patch: social-link columns for public.profiles.
-- Run once in the Supabase SQL editor (project ptqabjgwahcomvvbftdk).
-- The app writes these on every profile save (ProfilesApi.upsertPublicProfile)
-- and the public profile shows them as icons-only links. Rows saved before
-- this runs simply show no social icons (the columns read as blank).
-- RLS is unchanged: anyone can read; the owner can insert/update their own row.
alter table public.profiles add column if not exists youtube_url text default '';
alter table public.profiles add column if not exists facebook_url text default '';
alter table public.profiles add column if not exists instagram_url text default '';
alter table public.profiles add column if not exists tiktok_url text default '';
alter table public.profiles add column if not exists website_url text default '';
