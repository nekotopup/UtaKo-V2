-- Dengar Bersama: room snapshot for lightweight realtime polling (members, suggestions, queue state).
create or replace function public.utako_rooms_get(p_code text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); r record;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    select * into r from public.live_rooms where code = upper(trim(p_code)) and ended_at is null;
    if not found then raise exception 'not_found' using errcode = 'P0001'; end if;
    return jsonb_build_object(
        'id', r.id, 'code', r.code, 'host', r.host, 'title', r.title, 'isPublic', r.is_public,
        'ended', r.ended_at is not null,
        'members', coalesce((
            select jsonb_agg(jsonb_build_object('userId', p.id, 'name', p.name, 'username', p.username, 'avatar', p.avatar_url, 'muted', m.muted, 'joinedAt', (extract(epoch from m.joined_at) * 1000)::bigint) order by m.joined_at)
            from public.live_members m join public.profiles p on p.id = m.user_id where m.room_id = r.id), '[]'::jsonb),
        'suggestions', coalesce((
            select jsonb_agg(jsonb_build_object('id', s.id, 'song', s.song, 'status', s.status, 'userId', s.user_id, 'createdAt', (extract(epoch from s.created_at) * 1000)::bigint) order by s.created_at)
            from public.live_suggestions s where s.room_id = r.id and s.created_at > now() - interval '6 hours'), '[]'::jsonb)
    );
end $$;
grant execute on function public.utako_rooms_get(text) to authenticated;
