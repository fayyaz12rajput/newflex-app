-- Full-movie cache for New Flex (same Supabase project as the app).
-- Run once in the Supabase SQL editor (project ptqabjgwahcomvvbftdk).
--
-- One row per TMDB movie: the resolved official free full movie on
-- YouTube, or NULL youtube_key when the movie was checked and no such
-- video exists. The app writes the row once (found or not-found) so the
-- YouTube search happens ONCE per movie globally, not once per user —
-- the 10,000 units/day YouTube quota is shared across ALL users.
--
-- The app re-verifies a cached video (status.embeddable + public +
-- full-length + official channel) with a 1-unit YouTube call before
-- showing "Watch Full Movie", and clears the row if the video is gone,
-- so the cache self-heals and never leaves a dead button behind.

create table if not exists public.full_movies (
  tmdb_id int primary key,
  title text not null default '',
  youtube_key text,
  channel_id text not null default '',
  channel_name text not null default '',
  duration_seconds int not null default 0,
  checked_at timestamptz not null default now()
);

alter table public.full_movies enable row level security;

-- Anyone (including guests, who also open movie details) can read the cache.
create policy "Anyone can read the full-movie cache"
  on public.full_movies for select
  using (true);

-- The app writes the resolution with the anon key, including for guests.
-- Rows only ever identify a public YouTube video id; nothing sensitive
-- is stored here.
create policy "Anyone can write the full-movie cache"
  on public.full_movies for insert
  with check (true);

create policy "Anyone can update the full-movie cache"
  on public.full_movies for update
  using (true);
