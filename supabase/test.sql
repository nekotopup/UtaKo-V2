-- Run after migrations on a local Supabase database with psql -v ON_ERROR_STOP=1 -f supabase/test.sql
begin;
insert into auth.users(id) values ('00000000-0000-0000-0000-000000000001'), ('00000000-0000-0000-0000-000000000002');
set local role authenticated;
set local request.jwt.claim.sub = '00000000-0000-0000-0000-000000000001';
insert into public.songs(id) values ('test-track');
insert into public.playlists(id, name) values ('00000000-0000-0000-0000-000000000003', 'test list');
insert into public.playlist_songs(playlist_id, song_id) values ('00000000-0000-0000-0000-000000000003', 'test-track');
insert into public.resume(queue) values ('{}');
select public.merge_account_listening_state(0);
select public.merge_account_listens('[{"device_id":"a","started_at":10,"song_id":"test-track","seconds_heard":5,"skipped":false}]');
select public.merge_account_listens('[{"device_id":"a","started_at":10,"song_id":"test-track","seconds_heard":1,"skipped":true}]');
select public.merge_account_recoveries('[{"date":"2026-01-01","recovered_at":12}]');
do $$ begin
    assert exists (select from public.listens where seconds_heard = 5 and not skipped);
    assert exists (select from public.listening_recoveries);
end $$;

set local request.jwt.claim.sub = '00000000-0000-0000-0000-000000000002';
do $$ begin
    assert not exists (select from public.playlists);
    assert not exists (select from public.playlist_songs);
    assert not exists (select from public.resume);
    assert not exists (select from public.listens);
    assert not exists (select from public.listening_recoveries);
    assert not exists (select from public.account_listening_state);
    insert into public.songs(id) values ('second-track');
    begin
        insert into public.playlist_songs(playlist_id, song_id) values ('00000000-0000-0000-0000-000000000003', 'second-track');
        raise exception 'Another account could write to the playlist';
    exception when insufficient_privilege then null;
    end;
end $$;

set local request.jwt.claim.sub = '00000000-0000-0000-0000-000000000001';
select public.merge_account_listening_state(12);
select public.merge_account_listening_state(0);
select public.merge_account_listens('[{"device_id":"a","started_at":10,"song_id":"test-track","seconds_heard":5,"skipped":false}]');
do $$ begin
    assert not exists (select from public.listens);
    assert not exists (select from public.listening_recoveries);
    assert exists (select from public.playlist_songs);
end $$;
set local role anon;
do $$ begin
    assert exists (select from public.songs where id = 'test-track');
    assert not has_table_privilege('public.listens', 'select');
    assert not has_function_privilege('public.merge_account_listens(jsonb)', 'execute');
end $$;
rollback;
