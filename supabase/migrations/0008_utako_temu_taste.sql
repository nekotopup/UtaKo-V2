-- Titik Temu taste upload: share one member's taste snapshot with every room they are in.
-- Body is the Auvalys-compatible taste snapshot JSON (app/src shared Temper engine writes it):
--   {"v":1,"at":<ms>,"songs":[{"id","t","a","d","th","w","l","k","e","r"}],"artists":[{"n","w","nb":[{"n","w"}]}],"langs":{"id":0.42}}
-- The snapshot is stored on every temu_members row of auth.uid(); utako_temu_get already returns it as memberList[].taste.

create or replace function public.utako_temu_set_taste(p_taste jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); n int;
begin
    if me is null then raise exception 'unauthorized' using errcode = 'P0001'; end if;
    if p_taste is null or jsonb_typeof(p_taste) <> 'object' then
        raise exception 'bad_request' using errcode = 'P0001';
    end if;
    if octet_length(p_taste::text) > 131072 then
        raise exception 'bad_request' using errcode = 'P0001';
    end if;
    -- keep only what the engine reads, so a crafted body cannot grow the row
    update public.temu_members
       set taste = jsonb_build_object(
               'v', coalesce(p_taste->'v', '1'::jsonb),
               'at', coalesce(p_taste->'at', '0'::jsonb),
               'songs', case when jsonb_typeof(p_taste->'songs') = 'array' then p_taste->'songs' else '[]'::jsonb end,
               'artists', case when jsonb_typeof(p_taste->'artists') = 'array' then p_taste->'artists' else '[]'::jsonb end,
               'langs', case when jsonb_typeof(p_taste->'langs') = 'object' then p_taste->'langs' else '{}'::jsonb end)
     where user_id = me;
    get diagnostics n = row_count;
    return jsonb_build_object('ok', true, 'updated', n);
end $$;

grant execute on function public.utako_temu_set_taste(jsonb) to authenticated;
