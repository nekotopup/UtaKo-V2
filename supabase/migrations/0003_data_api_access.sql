-- Apply after 0001 and 0002. Supabase projects can have different default grants.
-- The listening RPCs run as the caller, so they need table access under RLS.
revoke all on public.songs, public.playlists, public.playlist_songs, public.resume,
    public.listens, public.listening_recoveries, public.account_listening_state
    from public, anon, authenticated;

grant usage on schema public to anon, authenticated;
grant select on public.songs to anon;
grant select, insert, update on public.songs, public.playlists, public.resume,
    public.account_listening_state to authenticated;
grant select, insert, update, delete on public.playlist_songs, public.listens to authenticated;
grant select, insert, delete on public.listening_recoveries to authenticated;

-- Each entry must also belong to a playlist owned by the signed-in user.
alter policy "playlist_songs own" on public.playlist_songs
    with check (user_id = (select auth.uid()) and exists (
        select 1 from public.playlists p
        where p.id = playlist_id and p.user_id = (select auth.uid())
    ));

revoke execute on function public.guard_account_listening() from public, anon, authenticated;
revoke execute on function public.merge_account_listening_state(bigint),
    public.merge_account_listens(jsonb), public.merge_account_recoveries(jsonb) from public, anon;
grant execute on function public.merge_account_listening_state(bigint),
    public.merge_account_listens(jsonb), public.merge_account_recoveries(jsonb) to authenticated;

notify pgrst, 'reload schema';
