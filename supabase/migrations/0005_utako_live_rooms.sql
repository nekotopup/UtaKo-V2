-- Dengar Bersama: live-room RPCs for the Utako backend (Auvalys-compatible /v1/rooms flow).
create or replace function public.utako_rooms_list() returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid();
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', r.id, 'code', r.code, 'host', r.host, 'title', r.title, 'isPublic', r.is_public,
            'members', (select count(*) from public.live_members m where m.room_id = r.id),
            'createdAt', (extract(epoch from r.created_at) * 1000)::bigint) order by r.created_at desc)
        from public.live_rooms r
        where r.ended_at is null and (r.is_public or r.host = me
            or exists (select 1 from public.live_members m where m.room_id = r.id and m.user_id = me))
    ), '[]'::jsonb);
end $$;

create or replace function public.utako_rooms_create(p_title text default '', p_public boolean default false) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); rid uuid; c text;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    loop
        c := upper(substr(md5(random()::text || clock_timestamp()::text), 1, 8));
        exit when not exists (select 1 from public.live_rooms where code = c);
    end loop;
    insert into public.live_rooms (code, host, title, is_public) values (c, me, coalesce(p_title, ''), coalesce(p_public, false)) returning id into rid;
    insert into public.live_members (room_id, user_id) values (rid, me);
    return jsonb_build_object('id', rid, 'code', c, 'host', me, 'title', coalesce(p_title, ''), 'isPublic', coalesce(p_public, false), 'members', 1);
end $$;

create or replace function public.utako_rooms_join(p_code text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); r record;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select * into r from public.live_rooms where code = upper(trim(p_code)) and ended_at is null;
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    if exists (select 1 from public.user_blocks b where b.user_id = r.host and b.blocked_id = me) then raise exception 'forbidden' using errcode = 'P0001'; end if;
    insert into public.live_members (room_id, user_id) values (r.id, me) on conflict do nothing;
    return jsonb_build_object('id', r.id, 'code', r.code, 'host', r.host, 'title', r.title, 'isPublic', r.is_public,
                              'members', (select count(*) from public.live_members where room_id = r.id));
end $$;

create or replace function public.utako_rooms_leave(p_id uuid) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); h uuid;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select host into h from public.live_rooms where id = p_id;
    delete from public.live_members where room_id = p_id and user_id = me;
    if h = me then update public.live_rooms set ended_at = now() where id = p_id; end if;
    return jsonb_build_object('ok', true);
end $$;

create or replace function public.utako_rooms_suggest(p_id uuid, p_song jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); sid uuid;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.live_members where room_id = p_id and user_id = me) then raise exception 'forbidden' using errcode = 'P0001'; end if;
    insert into public.live_suggestions (room_id, user_id, song) values (p_id, me, coalesce(p_song, '{}'::jsonb)) returning id into sid;
    return jsonb_build_object('id', sid, 'status', 'pending');
end $$;

create or replace function public.utako_rooms_decide(p_suggestion uuid, p_approve boolean) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); s record;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select * into s from public.live_suggestions where id = p_suggestion;
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    if not exists (select 1 from public.live_rooms where id = s.room_id and host = me) then raise exception 'forbidden' using errcode = 'P0001'; end if;
    update public.live_suggestions set status = case when coalesce(p_approve, false) then 'approved' else 'rejected' end where id = p_suggestion;
    return jsonb_build_object('id', p_suggestion, 'status', case when coalesce(p_approve, false) then 'approved' else 'rejected' end);
end $$;

grant execute on function public.utako_rooms_list() to authenticated;
grant execute on function public.utako_rooms_create(text, boolean) to authenticated;
grant execute on function public.utako_rooms_join(text) to authenticated;
grant execute on function public.utako_rooms_leave(uuid) to authenticated;
grant execute on function public.utako_rooms_suggest(uuid, jsonb) to authenticated;
grant execute on function public.utako_rooms_decide(uuid, boolean) to authenticated;
