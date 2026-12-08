import test from 'node:test';
import assert from 'node:assert/strict';
import { webcrypto } from 'node:crypto';
import { SpotifySession, callbackUrl, parseLink, apiUrl, challenge, loadContent, playbackRequest } from '../site/spotify/spotify.mjs';

const clientId = 'a'.repeat(32);
const id = 'a'.repeat(22);
const trackUri = `spotify:track:${id}`;
const redirect = 'https://example.test/spotify/';
const json = (value, status = 200, headers) => new Response(JSON.stringify(value), { status, headers });
const tokens = (extra = {}) => ({ access_token: 'access', refresh_token: 'refresh', expires_in: 3600, ...extra });
const track = (extra = {}) => ({ name: 'Song', type: 'track', uri: trackUri, artists: [{ name: 'Artist' }], duration_ms: 123000, ...extra });
function storage() {
  const values = new Map();
  return { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value), removeItem: key => values.delete(key) };
}
function signed(fetcher) {
  const store = storage();
  store.setItem('utako.spotify.session', JSON.stringify({ clientId, refreshToken: 'refresh' }));
  const session = new SpotifySession(store, fetcher, webcrypto);
  return { session, store };
}
async function pending(fetcher = async () => json(tokens())) {
  const store = storage();
  const session = new SpotifySession(store, fetcher, webcrypto);
  const url = new URL(await session.authorize(clientId, redirect));
  const callback = `${redirect}?code=code&state=${url.searchParams.get('state')}`;
  return { session, store, url, callback };
}

test('PKCE SHA256 RFC 7636 vector', async () => {
  assert.equal(await challenge('dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk', webcrypto), 'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM');
});

test('strict Spotify URL/URI parsing and HTTPS or numeric-loopback callback', () => {
  for (const value of [trackUri, `https://open.spotify.com/track/${id}?si=test`, `https://open.spotify.com/intl-id/track/${id}`]) {
    assert.deepEqual(parseLink(value), { type: 'track', id, uri: trackUri });
  }
  for (const value of [`https://open.spotify.com.evil.test/track/${id}`, `https://user@open.spotify.com/track/${id}`, `http://open.spotify.com/track/${id}`, 'javascript:alert(1)', `spotify:artist:${id}`, `spotify:track:${id}:extra`, 'https://spotify.link/short']) {
    assert.throws(() => parseLink(value));
  }
  assert.equal(callbackUrl(`${redirect}?code=secret#hash`), redirect);
  assert.equal(callbackUrl('http://127.0.0.1:8080/spotify/'), 'http://127.0.0.1:8080/spotify/');
  assert.equal(callbackUrl('http://[::1]:8080/spotify/'), 'http://[::1]:8080/spotify/');
  for (const value of ['http://localhost:8080/', 'http://192.168.1.1/', 'file:///page.html']) assert.throws(() => callbackUrl(value));
});

test('API rejects off-origin pagination before accessing credentials', async () => {
  const session = new SpotifySession(storage(), () => assert.fail('must not fetch'), webcrypto);
  for (const value of ['https://evil.test/v1/tracks', 'https://api.spotify.com.evil.test/v1/', 'https://user@api.spotify.com/v1/me', 'https://api.spotify.com/accounts', '/v1/me#secret']) {
    assert.throws(() => apiUrl(value));
    await assert.rejects(session.api(value), /URL API/);
  }
});

test('PKCE authorization callback exchange and replay rejection; secret never required', async () => {
  let request;
  const { session, store, url, callback } = await pending(async (url, options) => { request = { url, options }; return json(tokens()); });
  assert.equal(url.searchParams.get('code_challenge_method'), 'S256');
  assert.equal(url.searchParams.get('redirect_uri'), redirect);
  await session.finish(callback);
  assert.equal(session.signedIn, true);
  assert.equal(request.url, 'https://accounts.spotify.com/api/token');
  assert.equal(request.options.body.get('client_secret'), null);
  assert.equal(request.options.body.get('client_id'), clientId);
  assert.equal(request.options.redirect, 'error');
  const saved = store.getItem('utako.spotify.session');
  assert.equal(saved.includes('access_token'), false);
  assert.equal(store.getItem('utako.spotify.pending'), null);
  await assert.rejects(session.finish(callback), /Callback/);
});

test('mismatched/missing/duplicate/expired callback, wrong path and denied login rejected', async () => {
  for (const scenario of ['mismatch', 'missing', 'duplicate', 'expired', 'future', 'path', 'denied']) {
    const { session, store, callback } = await pending(() => assert.fail('invalid callback must not fetch'));
    let value = new URL(callback);
    if (scenario === 'mismatch') value.searchParams.set('state', 'wrong');
    if (scenario === 'missing') value.searchParams.delete('state');
    if (scenario === 'duplicate') value.searchParams.append('state', value.searchParams.get('state'));
    if (scenario === 'expired' || scenario === 'future') {
      const saved = JSON.parse(store.getItem('utako.spotify.pending'));
      saved.created = Date.now() + (scenario === 'future' ? 60_000 : -700_000);
      store.setItem('utako.spotify.pending', JSON.stringify(saved));
    }
    if (scenario === 'path') value.pathname += 'other';
    if (scenario === 'denied') { value.searchParams.delete('code'); value.searchParams.set('error', 'access_denied'); }
    await assert.rejects(session.finish(value.href), /Callback|ditolak/);
    assert.equal(store.getItem('utako.spotify.pending'), null);
  }
});

test('blocked browser storage fails login safely', async () => {
  const blocked = { getItem() { throw Error('blocked'); }, setItem() { throw Error('blocked'); }, removeItem() { throw Error('blocked'); } };
  const session = new SpotifySession(blocked, () => assert.fail('no request'), webcrypto);
  assert.equal(session.signedIn, false);
  await assert.rejects(session.authorize(clientId, redirect), /sessionStorage/);
});

test('one concurrent refresh, rotation retained, missing new refresh token preserves old', async () => {
  let count = 0;
  const { session, store } = signed(async () => { count++; return json(tokens({ refresh_token: count === 1 ? 'rotated' : undefined })); });
  const [one, two] = await Promise.all([session.token(), session.token()]);
  assert.equal(one, two);
  assert.equal(count, 1);
  session.accessToken = '';
  await session.token();
  assert.equal(count, 2);
  assert.equal(JSON.parse(store.getItem('utako.spotify.session')).refreshToken, 'rotated');
});

test('401 retries once then logs out; non-idempotent SDK operations are not retried here', async () => {
  let api = 0, refresh = 0;
  const { session } = signed(async url => {
    if (url.includes('/api/token')) { refresh++; return json(tokens({ access_token: `access${refresh}` })); }
    api++;
    return json({ error: { status: 401 } }, 401);
  });
  await assert.rejects(session.api('me/player'), error => error.status === 401);
  assert.equal(api, 2);
  assert.equal(refresh, 2);
  assert.equal(session.signedIn, false);
});

test('forbidden and quota responses do not spin or leak upstream error data', async () => {
  for (const status of [403, 429]) {
    let api = 0;
    const { session } = signed(async url => {
      if (url.includes('/api/token')) return json(tokens());
      api++;
      return json({ error: { reason: 'QUOTA_EXCEEDED', message: 'secret-upstream-data' } }, status, { 'Retry-After': '15' });
    });
    await assert.rejects(session.api('me/player'), error => {
      assert.equal(error.status, status);
      assert.equal(error.message.includes('secret-upstream-data'), false);
      if (status === 429) assert.match(error.message, /Kuota.*15 detik/);
      return true;
    });
    assert.equal(api, 1);
  }
});

test('logout during token exchange cannot restore session; unrelated storage retained', async () => {
  let complete;
  const { session, store } = signed(() => new Promise(resolve => { complete = resolve; }));
  store.setItem('other.app', 'keep');
  const work = session.token();
  session.logout();
  complete(json(tokens()));
  await assert.rejects(work, error => error.name === 'AbortError');
  assert.equal(session.signedIn, false);
  assert.equal(store.getItem('utako.spotify.session'), null);
  assert.equal(store.getItem('other.app'), 'keep');
});

test('logout or import cancellation aborts in-flight API and prevents stale result', async () => {
  for (const logout of [true, false]) {
    let complete;
    const { session } = signed(() => new Promise(resolve => { complete = resolve; }));
    session.accessToken = 'ready'; session.expiresAt = Date.now() + 100_000;
    const controller = new AbortController();
    const work = session.api('tracks/x', { signal: controller.signal });
    await Promise.resolve();
    if (logout) session.logout(); else controller.abort();
    complete(json(track()));
    await assert.rejects(work, error => error.name === 'AbortError');
  }
});

test('loads >100 playlist items with duplicates, null, episode, local, restricted placeholders and original positions', async () => {
  const entries = Array.from({ length: 123 }, () => ({ item: track() }));
  entries[1] = { item: null };
  entries[2] = { item: track({ type: 'episode' }) };
  entries[3] = { is_local: true, item: track() };
  entries[4] = { item: track({ is_playable: false }) };
  entries[5] = { item: track({ restrictions: { reason: 'market' } }) };
  const session = { api: async path => {
    const url = new URL(apiUrl(path));
    if (!url.pathname.endsWith('/items')) return { name: '<script>not HTML</script>', snapshot_id: 'same' };
    const offset = Number(url.searchParams.get('offset') || 0);
    return { total: 123, items: entries.slice(offset, offset + 50), next: offset + 50 < 123 ? `${url.origin}${url.pathname}?offset=${offset + 50}` : null };
  } };
  const content = await loadContent(session, `spotify:playlist:${id}`);
  assert.equal(content.entries.length, 123);
  assert.equal(content.entries[0].uri, content.entries[122].uri);
  assert.equal(content.entries[122].position, 122);
  assert.deepEqual(content.entries.slice(1, 6).map(entry => entry.uri), Array(5).fill(null));
  const request = playbackRequest(content, content.entries[122], 'browser-device');
  assert.equal(request.path, 'me/player/play?device_id=browser-device');
  assert.deepEqual(request.body, { context_uri: `spotify:playlist:${id}`, offset: { position: 122 } });
});

test('failed, repeated, off-origin or incomplete later page never returns partial success', async () => {
  for (const scenario of ['failed', 'repeated', 'origin', 'incomplete', 'totalChanged']) {
    let page = 0;
    const session = { api: async path => {
      if (!path.includes('/items')) return { name: 'Playlist' };
      page++;
      if (page > 1 && scenario === 'failed') throw Error('network failed');
      return {
        items: [{ item: track() }], total: page > 1 && scenario === 'totalChanged' ? 3 : 2,
        next: scenario === 'incomplete' ? null : scenario === 'origin' ? 'https://evil.test/v1/steal' :
          scenario === 'repeated' ? `https://api.spotify.com/v1/playlists/${id}/items?limit=50` :
            page === 1 ? `https://api.spotify.com/v1/playlists/${id}/items?offset=1` : null,
      };
    } };
    await assert.rejects(loadContent(session, `spotify:playlist:${id}`));
  }
});

test('playlist snapshot changes reject mixed-version lists', async () => {
  let metadataCalls = 0;
  const session = { api: async path => {
    if (path.includes('/items')) return { total: 1, items: [{ item: track() }], next: null };
    return { name: 'Playlist', snapshot_id: ++metadataCalls === 1 ? 'before' : 'after' };
  } };
  await assert.rejects(loadContent(session, `spotify:playlist:${id}`), /Playlist berubah/);
});

test('album and individual track use original context or URI, not search replacement', async () => {
  for (const type of ['album', 'track']) {
    const session = { api: async path => path.includes('/tracks?') ? { items: [track()], total: 1, next: null } : { ...track(), name: 'Title' } };
    const content = await loadContent(session, `spotify:${type}:${id}`);
    assert.equal(content.entries[0].uri, trackUri);
    assert.deepEqual(playbackRequest(content, content.entries[0], 'device').body,
      type === 'track' ? { uris: [trackUri] } : { context_uri: `spotify:album:${id}`, offset: { position: 0 } });
    assert.throws(() => playbackRequest(content, content.entries[0], ''), /belum siap/);
    assert.throws(() => playbackRequest(content, { position: 0, uri: null }, 'device'), /belum siap/);
  }
});
