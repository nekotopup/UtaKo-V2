-- Auvalys-compatible social backend (ported 1:1 feature set: profiles, banners, usernames, stats, Titik Temu, live rooms).
-- All tables are protected by RLS; identities come from auth.uid() only.

create extension if not exists citext;

-- ---------- profiles ----------
create table if not exists public.profiles (
    id uuid primary key references auth.users (id) on delete cascade,
    username citext unique,
    name text not null default '',
    avatar_url text,
    banner_url text,
    share_stats boolean not null default true,
    role text not null default 'user' check (role in ('user', 'admin')),
    username_changed_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists profiles_username_idx on public.profiles (lower(username::text));

-- keep auth metadata and profiles in sync for new sign-ups
create or replace function public.handle_new_profile() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    insert into public.profiles (id, name, avatar_url, banner_url, username)
    values (
        new.id,
        coalesce(new.raw_user_meta_data->>'full_name', new.raw_user_meta_data->>'name', ''),
        new.raw_user_meta_data->>'avatar_url',
        new.raw_user_meta_data->>'banner_url',
        nullif(new.raw_user_meta_data->>'user_name', '')
    )
    on conflict (id) do nothing;
    return new;
end $$;

drop trigger if exists on_auth_user_created_profile on auth.users;
create trigger on_auth_user_created_profile after insert on auth.users
    for each row execute function public.handle_new_profile();

-- legacy users who signed up before this migration
insert into public.profiles (id, name, avatar_url, username)
select u.id,
       coalesce(u.raw_user_meta_data->>'full_name', u.raw_user_meta_data->>'name', ''),
       u.raw_user_meta_data->>'avatar_url',
       nullif(u.raw_user_meta_data->>'user_name', '')
from auth.users u
on conflict (id) do nothing;

-- ---------- shared stats (public profile) ----------
create table if not exists public.profile_stats (
    user_id uuid primary key references public.profiles (id) on delete cascade,
    minutes_month int not null default 0,
    minutes_total int not null default 0,
    plays int not null default 0,
    streak int not null default 0,
    best int not null default 0,
    top_songs jsonb not null default '[]'::jsonb,
    top_artists jsonb not null default '[]'::jsonb,
    updated_at timestamptz not null default now()
);

-- ---------- Titik Temu (taste matching rooms, max 10 members, max 20 per user) ----------
create table if not exists public.temu (
    id uuid primary key default gen_random_uuid(),
    name text not null default '',
    invite_code text not null unique,
    owner uuid not null default auth.uid() references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now()
);

create table if not exists public.temu_members (
    temu_id uuid not null references public.temu (id) on delete cascade,
    user_id uuid not null references public.profiles (id) on delete cascade,
    taste jsonb not null default '{}'::jsonb,
    joined_at timestamptz not null default now(),
    primary key (temu_id, user_id)
);

-- ---------- Dengar Bersama (live rooms) ----------
create table if not exists public.live_rooms (
    id uuid primary key default gen_random_uuid(),
    code text not null unique,
    host uuid not null default auth.uid() references public.profiles (id) on delete cascade,
    title text not null default '',
    is_public boolean not null default false,
    created_at timestamptz not null default now(),
    ended_at timestamptz
);

create table if not exists public.live_members (
    room_id uuid not null references public.live_rooms (id) on delete cascade,
    user_id uuid not null references public.profiles (id) on delete cascade,
    joined_at timestamptz not null default now(),
    muted boolean not null default false,
    primary key (room_id, user_id)
);

create table if not exists public.live_suggestions (
    id uuid primary key default gen_random_uuid(),
    room_id uuid not null references public.live_rooms (id) on delete cascade,
    user_id uuid not null references public.profiles (id) on delete cascade,
    song jsonb not null,
    status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
    created_at timestamptz not null default now()
);

create table if not exists public.user_blocks (
    user_id uuid not null default auth.uid() references public.profiles (id) on delete cascade,
    blocked_id uuid not null references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, blocked_id)
);

-- ---------- RLS ----------
alter table public.profiles enable row level security;
alter table public.profile_stats enable row level security;
alter table public.temu enable row level security;
alter table public.temu_members enable row level security;
alter table public.live_rooms enable row level security;
alter table public.live_members enable row level security;
alter table public.live_suggestions enable row level security;
alter table public.user_blocks enable row level security;

drop policy if exists "profiles read" on public.profiles;
drop policy if exists "profiles insert own" on public.profiles;
drop policy if exists "profiles update own" on public.profiles;
create policy "profiles read" on public.profiles for select to authenticated using (true);
create policy "profiles insert own" on public.profiles for insert to authenticated with check (id = (select auth.uid()));
create policy "profiles update own" on public.profiles for update to authenticated using (id = (select auth.uid())) with check (id = (select auth.uid()));

drop policy if exists "stats read if shared" on public.profile_stats;
drop policy if exists "stats write own" on public.profile_stats;
create policy "stats read if shared" on public.profile_stats for select to authenticated using (
    user_id = (select auth.uid()) or exists (select 1 from public.profiles p where p.id = user_id and p.share_stats)
);
create policy "stats write own" on public.profile_stats for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

drop policy if exists "temu members read" on public.temu;
drop policy if exists "temu insert" on public.temu;
drop policy if exists "temu update owner" on public.temu;
create policy "temu members read" on public.temu for select to authenticated using (
    exists (select 1 from public.temu_members m where m.temu_id = id and m.user_id = (select auth.uid()))
);
create policy "temu insert" on public.temu for insert to authenticated with check (owner = (select auth.uid()));
create policy "temu update owner" on public.temu for update to authenticated using (owner = (select auth.uid())) with check (owner = (select auth.uid()));

drop policy if exists "temu_members read" on public.temu_members;
drop policy if exists "temu_members insert self" on public.temu_members;
drop policy if exists "temu_members delete self" on public.temu_members;
create policy "temu_members read" on public.temu_members for select to authenticated using (
    user_id = (select auth.uid()) or exists (select 1 from public.temu_members x where x.temu_id = temu_id and x.user_id = (select auth.uid()))
);
create policy "temu_members insert self" on public.temu_members for insert to authenticated with check (user_id = (select auth.uid()));
create policy "temu_members delete self" on public.temu_members for delete to authenticated using (user_id = (select auth.uid()));

drop policy if exists "rooms read" on public.live_rooms;
drop policy if exists "rooms insert" on public.live_rooms;
drop policy if exists "rooms update host" on public.live_rooms;
create policy "rooms read" on public.live_rooms for select to authenticated using (
    is_public or host = (select auth.uid()) or exists (select 1 from public.live_members m where m.room_id = id and m.user_id = (select auth.uid()))
);
create policy "rooms insert" on public.live_rooms for insert to authenticated with check (host = (select auth.uid()));
create policy "rooms update host" on public.live_rooms for update to authenticated using (host = (select auth.uid())) with check (host = (select auth.uid()));

drop policy if exists "live_members read" on public.live_members;
drop policy if exists "live_members self" on public.live_members;
create policy "live_members read" on public.live_members for select to authenticated using (
    user_id = (select auth.uid()) or exists (select 1 from public.live_rooms r where r.id = room_id and (r.host = (select auth.uid()) or r.is_public))
);
create policy "live_members self" on public.live_members for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

drop policy if exists "suggestions read" on public.live_suggestions;
drop policy if exists "suggestions insert" on public.live_suggestions;
drop policy if exists "suggestions host update" on public.live_suggestions;
create policy "suggestions read" on public.live_suggestions for select to authenticated using (
    user_id = (select auth.uid()) or exists (select 1 from public.live_rooms r where r.id = room_id and r.host = (select auth.uid()))
);
create policy "suggestions insert" on public.live_suggestions for insert to authenticated with check (
    user_id = (select auth.uid()) and exists (select 1 from public.live_members m where m.room_id = room_id and m.user_id = (select auth.uid()))
);
create policy "suggestions host update" on public.live_suggestions for update to authenticated using (
    exists (select 1 from public.live_rooms r where r.id = room_id and r.host = (select auth.uid()))
);

drop policy if exists "blocks own" on public.user_blocks;
create policy "blocks own" on public.user_blocks for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

-- ---------- RPCs (Auvalys API surface) ----------
create or replace function public.utako_username_available(p_name text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare n text := lower(trim(p_name)); taken boolean;
begin
    if n !~ '^[a-z0-9_]{3,20}$' then
        return jsonb_build_object('name', n, 'available', false, 'reason', 'invalid');
    end if;
    if n in ('admin', 'auvalys', 'utako', 'support', 'official', 'staff') then
        return jsonb_build_object('name', n, 'available', false, 'reason', 'reserved');
    end if;
    taken := exists (select 1 from public.profiles where lower(username::text) = n);
    return jsonb_build_object('name', n, 'available', not taken, 'reason', case when taken then 'taken' else null end);
end $$;

create or replace function public.utako_set_username(p_name text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); n text := lower(trim(p_name)); last timestamptz;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    if not (public.utako_username_available(n)->>'available')::boolean then
        raise exception '%', coalesce(public.utako_username_available(n)->>'reason', 'bad_request') using errcode = 'P0001';
    end if;
    select username_changed_at into last from public.profiles where id = me;
    if last is not null and now() - last < interval '30 days' then
        raise exception 'too_soon' using errcode = 'P0001';
    end if;
    update public.profiles set username = n, username_changed_at = now(), updated_at = now() where id = me;
    return jsonb_build_object('name', n, 'available', false, 'reason', null);
end $$;

create or replace function public.utako_get_my_profile() returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); r record;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select id, username, name, avatar_url, banner_url, share_stats, role, created_at into r from public.profiles where id = me;
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    return jsonb_build_object(
        'id', r.id, 'username', r.username, 'name', r.name, 'avatar', r.avatar_url, 'banner', r.banner_url,
        'shareStats', r.share_stats, 'role', r.role, 'createdAt', (extract(epoch from r.created_at) * 1000)::bigint
    );
end $$;

create or replace function public.utako_patch_my_profile(p_body jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); v_name text; v_avatar text; v_banner text; v_share boolean;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    v_name := nullif(trim(coalesce(p_body->>'name', '')), '');
    v_avatar := nullif(p_body->>'avatar', '');
    v_banner := nullif(p_body->>'banner', '');
    v_share := case when p_body ? 'shareStats' then (p_body->>'shareStats')::boolean else null end;
    if v_name is not null and length(v_name) > 60 then raise exception 'bad_request' using errcode = 'P0001'; end if;
    update public.profiles set
        name = coalesce(v_name, name),
        avatar_url = case when p_body ? 'avatar' then v_avatar else avatar_url end,
        banner_url = case when p_body ? 'banner' then v_banner else banner_url end,
        share_stats = coalesce(v_share, share_stats),
        updated_at = now()
    where id = me;
    return public.utako_get_my_profile();
end $$;

create or replace function public.utako_public_profile(p_user uuid) returns jsonb
language plpgsql security definer set search_path = public as $$
declare r record; s record;
begin
    select id, username, name, avatar_url, banner_url, share_stats, role, created_at into r from public.profiles where id = p_user;
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    select * into s from public.profile_stats where user_id = p_user;
    return jsonb_build_object(
        'user', jsonb_build_object('id', r.id, 'username', r.username, 'name', r.name, 'avatar', r.avatar_url, 'banner', r.banner_url,
                                   'role', r.role, 'createdAt', (extract(epoch from r.created_at) * 1000)::bigint),
        'stats', case when r.share_stats and s.user_id is not null then jsonb_build_object(
            'minutesMonth', s.minutes_month, 'minutesTotal', s.minutes_total, 'plays', s.plays, 'streak', s.streak, 'best', s.best,
            'topSongs', s.top_songs, 'topArtists', s.top_artists) else null end
    );
end $$;

create or replace function public.utako_put_stats(p_body jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid();
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    insert into public.profile_stats (user_id, minutes_month, minutes_total, plays, streak, best, top_songs, top_artists, updated_at)
    values (me,
            coalesce((p_body->>'minutesMonth')::int, 0), coalesce((p_body->>'minutesTotal')::int, 0),
            coalesce((p_body->>'plays')::int, 0), coalesce((p_body->>'streak')::int, 0), coalesce((p_body->>'best')::int, 0),
            coalesce(p_body->'topSongs', '[]'::jsonb), coalesce(p_body->'topArtists', '[]'::jsonb), now())
    on conflict (user_id) do update set
        minutes_month = excluded.minutes_month, minutes_total = excluded.minutes_total, plays = excluded.plays,
        streak = excluded.streak, best = excluded.best, top_songs = excluded.top_songs, top_artists = excluded.top_artists, updated_at = now();
    return jsonb_build_object('ok', true);
end $$;

create or replace function public.utako_temu_list() returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid();
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', t.id, 'name', t.name, 'inviteCode', t.invite_code, 'owner', t.owner,
            'members', (select count(*) from public.temu_members m where m.temu_id = t.id),
            'createdAt', (extract(epoch from t.created_at) * 1000)::bigint) order by t.created_at desc)
        from public.temu t
        join public.temu_members mm on mm.temu_id = t.id and mm.user_id = me
    ), '[]'::jsonb);
end $$;

create or replace function public.utako_temu_create(p_name text default '') returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); rid uuid; code text; count_mine int;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select count(*) into count_mine from public.temu_members where user_id = me;
    if count_mine >= 20 then raise exception 'too_many' using errcode = 'P0001'; end if;
    loop
        code := upper(substr(md5(random()::text || clock_timestamp()::text), 1, 8));
        exit when not exists (select 1 from public.temu where invite_code = code);
    end loop;
    insert into public.temu (name, invite_code, owner) values (coalesce(nullif(trim(p_name), ''), 'Titik Temu'), code, me) returning id into rid;
    insert into public.temu_members (temu_id, user_id) values (rid, me);
    return jsonb_build_object('id', rid, 'name', coalesce(nullif(trim(p_name), ''), 'Titik Temu'), 'inviteCode', code, 'owner', me,
                              'members', 1, 'createdAt', (extract(epoch from now()) * 1000)::bigint);
end $$;

create or replace function public.utako_temu_join(p_code text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); t record; c int; mine int; already boolean;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select * into t from public.temu where invite_code = upper(trim(p_code));
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    select exists(select 1 from public.temu_members where temu_id = t.id and user_id = me) into already;
    if already then
        return jsonb_build_object('id', t.id, 'name', t.name, 'inviteCode', t.invite_code, 'owner', t.owner, 'members', (select count(*) from public.temu_members where temu_id = t.id));
    end if;
    select count(*) into c from public.temu_members where temu_id = t.id;
    if c >= 10 then raise exception 'full' using errcode = 'P0001'; end if;
    select count(*) into mine from public.temu_members where user_id = me;
    if mine >= 20 then raise exception 'too_many' using errcode = 'P0001'; end if;
    insert into public.temu_members (temu_id, user_id) values (t.id, me);
    return jsonb_build_object('id', t.id, 'name', t.name, 'inviteCode', t.invite_code, 'owner', t.owner, 'members', c + 1);
end $$;

create or replace function public.utako_temu_get(p_id uuid) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); t record;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select * into t from public.temu where id = p_id;
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.temu_members where temu_id = p_id and user_id = me) then raise exception 'forbidden' using errcode = 'P0001'; end if;
    return jsonb_build_object(
        'id', t.id, 'name', t.name, 'inviteCode', t.invite_code, 'owner', t.owner,
        'createdAt', (extract(epoch from t.created_at) * 1000)::bigint,
        'memberList', coalesce((
            select jsonb_agg(jsonb_build_object('userId', p.id, 'name', p.name, 'username', p.username, 'avatar', p.avatar_url, 'taste', m.taste, 'joinedAt', (extract(epoch from m.joined_at) * 1000)::bigint))
            from public.temu_members m join public.profiles p on p.id = m.user_id where m.temu_id = p_id), '[]'::jsonb)
    );
end $$;

create or replace function public.utako_temu_leave(p_id uuid) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid();
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    delete from public.temu_members where temu_id = p_id and user_id = me;
    if not exists (select 1 from public.temu_members where temu_id = p_id) then
        delete from public.temu where id = p_id;
    end if;
    return jsonb_build_object('ok', true);
end $$;

-- ---------- Storage: avatars & banners ----------
insert into storage.buckets (id, name, public) values ('avatars', 'avatars', true), ('banners', 'banners', true)
on conflict (id) do nothing;

drop policy if exists "avatars public read" on storage.objects;
drop policy if exists "avatars own write" on storage.objects;
drop policy if exists "banners public read" on storage.objects;
drop policy if exists "banners own write" on storage.objects;
create policy "avatars public read" on storage.objects for select to anon, authenticated using (bucket_id = 'avatars');
create policy "avatars own write" on storage.objects for all to authenticated
    using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text)
    with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "banners public read" on storage.objects for select to anon, authenticated using (bucket_id = 'banners');
create policy "banners own write" on storage.objects for all to authenticated
    using (bucket_id = 'banners' and (storage.foldername(name))[1] = (select auth.uid())::text)
    with check (bucket_id = 'banners' and (storage.foldername(name))[1] = (select auth.uid())::text);

grant execute on function public.utako_username_available(text) to authenticated, anon;
grant execute on function public.utako_set_username(text) to authenticated;
grant execute on function public.utako_get_my_profile() to authenticated;
grant execute on function public.utako_patch_my_profile(jsonb) to authenticated;
grant execute on function public.utako_public_profile(uuid) to authenticated;
grant execute on function public.utako_put_stats(jsonb) to authenticated;
grant execute on function public.utako_temu_list() to authenticated;
grant execute on function public.utako_temu_create(text) to authenticated;
grant execute on function public.utako_temu_join(text) to authenticated;
grant execute on function public.utako_temu_get(uuid) to authenticated;
grant execute on function public.utako_temu_leave(uuid) to authenticated;
