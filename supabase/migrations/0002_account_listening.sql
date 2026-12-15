-- Account listening only. Existing listens and guest history are retained; no ownership guesses.
create table if not exists public.listening_recoveries (
    user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
    date date not null,
    recovered_at bigint not null,
    primary key (user_id, date)
);
create table if not exists public.account_listening_state (
    user_id uuid primary key default auth.uid() references auth.users(id) on delete cascade,
    cleared_before bigint not null default 0 check (cleared_before >= 0)
);
alter table public.listening_recoveries enable row level security;
alter table public.account_listening_state enable row level security;
drop policy if exists "recoveries own" on public.listening_recoveries;
drop policy if exists "listening state own" on public.account_listening_state;
create policy "recoveries own" on public.listening_recoveries for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy "listening state own" on public.account_listening_state for all to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

-- One account lock serializes clear and writes, including stale offline clients.
create or replace function public.guard_account_listening() returns trigger
language plpgsql security invoker set search_path = public as $$
declare cutoff bigint;
begin
    if new.user_id is distinct from auth.uid() then raise exception 'Account mismatch'; end if;
    perform pg_advisory_xact_lock(hashtextextended(new.user_id::text, 0));
    select s.cleared_before into cutoff from public.account_listening_state s where s.user_id = new.user_id;
    if tg_table_name = 'listens' then
        if new.started_at <= coalesce(cutoff, 0) then return null; end if;
        if new.seconds_heard < 0 or new.song_id like 'local:%' then raise exception 'Invalid listen'; end if;
        if tg_op = 'UPDATE' and new.seconds_heard < old.seconds_heard then
            new.seconds_heard := old.seconds_heard;
            new.skipped := old.skipped;
        end if;
    else
        if new.recovered_at <= coalesce(cutoff, 0) then return null; end if;
    end if;
    return new;
end $$;
create or replace trigger account_listen_guard before insert or update on public.listens
    for each row execute function public.guard_account_listening();
create or replace trigger account_recovery_guard before insert or update on public.listening_recoveries
    for each row execute function public.guard_account_listening();

create or replace function public.merge_account_listening_state(cleared_before bigint) returns jsonb
language plpgsql security invoker set search_path = public as $$
declare owner uuid := auth.uid(); cutoff bigint;
begin
    if owner is null or cleared_before < 0 then raise exception 'Sign in first'; end if;
    perform pg_advisory_xact_lock(hashtextextended(owner::text, 0));
    insert into public.account_listening_state as s(user_id, cleared_before) values (owner, $1)
        on conflict (user_id) do update set cleared_before = greatest(s.cleared_before, excluded.cleared_before)
        returning s.cleared_before into cutoff;
    delete from public.listens where user_id = owner and started_at <= cutoff;
    delete from public.listening_recoveries where user_id = owner and recovered_at <= cutoff;
    return jsonb_build_object('cleared_before', cutoff);
end $$;

-- Identity comes exclusively from auth.uid(), never JSON supplied by client.
create or replace function public.merge_account_listens(entries jsonb) returns void
language plpgsql security invoker set search_path = public as $$
declare owner uuid := auth.uid();
begin
    if owner is null then raise exception 'Sign in first'; end if;
    if jsonb_typeof(entries) <> 'array' or jsonb_array_length(entries) > 500 then raise exception 'Invalid batch'; end if;
    perform pg_advisory_xact_lock(hashtextextended(owner::text, 0));
    insert into public.listens as l(user_id, device_id, started_at, song_id, seconds_heard, skipped)
        select owner, e.device_id, e.started_at, e.song_id, e.seconds_heard, e.skipped
        from jsonb_to_recordset(entries) as e(device_id text, started_at bigint, song_id text, seconds_heard int, skipped boolean)
        on conflict (user_id, device_id, started_at) do update set
            seconds_heard = greatest(l.seconds_heard, excluded.seconds_heard),
            skipped = case when excluded.seconds_heard >= l.seconds_heard then excluded.skipped else l.skipped end;
end $$;

create or replace function public.merge_account_recoveries(entries jsonb) returns void
language plpgsql security invoker set search_path = public as $$
declare owner uuid := auth.uid();
begin
    if owner is null then raise exception 'Sign in first'; end if;
    if jsonb_typeof(entries) <> 'array' or jsonb_array_length(entries) > 500 then raise exception 'Invalid batch'; end if;
    perform pg_advisory_xact_lock(hashtextextended(owner::text, 0));
    insert into public.listening_recoveries(user_id, date, recovered_at)
        select owner, e.date, e.recovered_at from jsonb_to_recordset(entries) as e(date date, recovered_at bigint)
        on conflict (user_id, date) do nothing;
end $$;

revoke all on function public.guard_account_listening() from public;
revoke all on function public.merge_account_listening_state(bigint) from public;
revoke all on function public.merge_account_listens(jsonb) from public;
revoke all on function public.merge_account_recoveries(jsonb) from public;
grant execute on function public.merge_account_listening_state(bigint) to authenticated;
grant execute on function public.merge_account_listens(jsonb) to authenticated;
grant execute on function public.merge_account_recoveries(jsonb) to authenticated;
