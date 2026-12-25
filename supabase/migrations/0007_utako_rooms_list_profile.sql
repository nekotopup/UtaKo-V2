-- Dengar Bersama: include host profile details on active rooms.
create or replace function public.utako_rooms_list() returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid();
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', r.id, 'code', r.code, 'host', r.host, 'title', r.title, 'isPublic', r.is_public,
            'hostUsername', p.username, 'hostName', p.name, 'avatar', p.avatar_url,
            'members', (select count(*) from public.live_members m where m.room_id = r.id),
            'createdAt', (extract(epoch from r.created_at) * 1000)::bigint) order by r.created_at desc)
        from public.live_rooms r left join public.profiles p on p.id = r.host
        where r.ended_at is null and (r.is_public or r.host = me
            or exists (select 1 from public.live_members m where m.room_id = r.id and m.user_id = me))
    ), '[]'::jsonb);
end $$;
grant execute on function public.utako_rooms_list() to authenticated;
