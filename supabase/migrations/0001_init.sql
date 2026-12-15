-- Utako accounts: playlists, listening log, last position.
-- Run all migrations in order in the Supabase SQL Editor or use `supabase db push`.
-- Song metadata is public. Row-level security keeps each user's library private.

create table if not exists public.songs (
    id text primary key,
    title text not null default '',
    artist text not null default '',
    duration_sec bigint not null default 0,
    thumbnail_url text,
    updated_at timestamptz not null default now()
);

create table if not exists public.playlists (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    name text not null,
    created_at bigint not null default 0,
    updated_at timestamptz not null default now()
);

create table if not exists public.playlist_songs (
    playlist_id uuid not null references public.playlists (id) on delete cascade,
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    song_id text not null references public.songs (id) on delete cascade,
    position int not null default 0,
    added_at bigint not null default 0,
    primary key (playlist_id, song_id)
);

create table if not exists public.listens (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    device_id text not null,
    started_at bigint not null,
    song_id text not null,
    seconds_heard int not null default 0,
    skipped boolean not null default false,
    primary key (user_id, device_id, started_at)
);

-- The queue and position of the last thing played; one row per user, so a new device picks up there.
create table if not exists public.resume (
    user_id uuid primary key default auth.uid() references auth.users (id) on delete cascade,
    queue jsonb not null,
    updated_at timestamptz not null default now()
);

create index if not exists listens_started_at_idx on public.listens (user_id, started_at);

alter table public.songs enable row level security;
alter table public.playlists enable row level security;
alter table public.playlist_songs enable row level security;
alter table public.listens enable row level security;
alter table public.resume enable row level security;

-- songs: shared metadata. Anyone may read it (a shared song page needs it without an account); only signed-in
-- listeners write it.
drop policy if exists "songs public read" on public.songs;
drop policy if exists "songs insert" on public.songs;
drop policy if exists "songs update" on public.songs;
create policy "songs public read" on public.songs for select to anon, authenticated using (true);
create policy "songs insert" on public.songs for insert to authenticated with check (true);
create policy "songs update" on public.songs for update to authenticated using (true) with check (true);

-- everything else: only your own rows
drop policy if exists "playlists own" on public.playlists;
drop policy if exists "playlist_songs own" on public.playlist_songs;
drop policy if exists "listens own" on public.listens;
drop policy if exists "resume own" on public.resume;
create policy "playlists own" on public.playlists for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy "playlist_songs own" on public.playlist_songs for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()) and exists (
        select 1 from public.playlists p where p.id = playlist_id and p.user_id = (select auth.uid())
    ));
create policy "listens own" on public.listens for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy "resume own" on public.resume for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
