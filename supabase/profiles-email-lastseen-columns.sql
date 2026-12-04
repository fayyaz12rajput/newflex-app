-- New Flex v1.3 patch: chat + presence columns for public.profiles.
-- Run once in the Supabase SQL editor (project ptqabjgwahcomvvbftdk).
-- last_seen: presence heartbeat. The app stamps it every ~60 s while it
-- is open (ProfilesApi.touchLastSeen); a contact counts as Online when
-- last_seen is within the last ~2 minutes, otherwise Offline. Null (or
-- a missing value) means Offline. No Realtime — REST polling only.
-- email: the owner's Gmail, written at profile save
-- (ProfilesApi.updateEmail). It is shown ONLY in 1:1 chat rows and
-- thread headers (WhatsApp-style: Gmail instead of a phone number) and
-- is NEVER rendered on the public profile page.
-- Rows saved before this runs simply show no Gmail and Offline presence
-- (the columns read as blank/null). RLS is unchanged: anyone can read;
-- the owner can insert/update their own row.
alter table public.profiles add column if not exists email text default '';
alter table public.profiles add column if not exists last_seen timestamptz;
