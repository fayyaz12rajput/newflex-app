-- New Flex reviews table — reference DDL.
-- Run this once in the Supabase SQL editor of the EXISTING project
-- ptqabjgwahcomvvbftdk (the same project RAJYAZ and New Flex already
-- use). The table is already created there; this file is kept in the
-- repo so the schema and policies are documented and reproducible.
-- One review per user per title (unique constraint); a user can only
-- insert/update/delete their own rows (RLS); anyone can read.
-- user_name stores the reviewer's display name at insert so public
-- reviews show who wrote them; rows without a name fall back to a
-- generic label in the app. Reviews are FINAL in the app: once
-- submitted a review cannot be edited or deleted from any screen
-- (the update/delete policies below still exist so account deletion
-- can remove the user's own rows).

create table if not exists public.reviews (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null,
  user_name text not null default '',
  tmdb_id integer not null,
  media_type text not null check (media_type in ('movie', 'tv')),
  rating smallint not null check (rating between 1 and 5),
  review_text text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint reviews_user_title_unique unique (user_id, tmdb_id, media_type)
);

-- For tables created before user_name existed (added 2026-12-04):
alter table public.reviews
  add column if not exists user_name text not null default '';

alter table public.reviews enable row level security;

drop policy if exists "Anyone can read reviews" on public.reviews;
create policy "Anyone can read reviews"
  on public.reviews for select using (true);

drop policy if exists "Users can insert their own reviews" on public.reviews;
create policy "Users can insert their own reviews"
  on public.reviews for insert with check (auth.uid() = user_id);

drop policy if exists "Users can update their own reviews" on public.reviews;
create policy "Users can update their own reviews"
  on public.reviews for update
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "Users can delete their own reviews" on public.reviews;
create policy "Users can delete their own reviews"
  on public.reviews for delete using (auth.uid() = user_id);
