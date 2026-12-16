// The account page: sign in, then the playlists and the last songs heard, as the phone synced them.
// The session lives in sessionStorage only: closing the tab signs the browser out, and nothing outlives it.
const cfg = window.UTAKO_SUPABASE;
const t = window.UtakoI18n?.t || (text => text);
const songCount = window.UtakoI18n?.songCount || (count => `${count} lagu`);
const KEY = 'utako.session';
const OAUTH_KEY = 'utako.oauth';
const $ = (s) => document.querySelector(s);

const auth = $('#auth'), lib = $('#library'), google = $('#googleSignIn'), status = $('#status');
let session = loadSession();

function loadSession() {
  try { return JSON.parse(sessionStorage.getItem(KEY) || 'null'); } catch { return null; }
}
function saveSession(s) {
  session = s;
  try { s ? sessionStorage.setItem(KEY, JSON.stringify(s)) : sessionStorage.removeItem(KEY); } catch { /* private window */ }
}
function say(text, bad = false) {
  status.textContent = text ? t(text) : '';
  status.className = bad ? 'error' : '';
}

async function authCall(path, body) {
  const r = await fetch(`${cfg.url}/auth/v1/${path}`, {
    method: 'POST',
    headers: { apikey: cfg.key, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  const text = await r.text();
  if (!r.ok) {
    let error;
    try { error = JSON.parse(text); } catch { /* non-JSON gateway response */ }
    throw new Error(error?.msg || error?.error_description || error?.message || `HTTP ${r.status}`);
  }
  return JSON.parse(text);
}

async function accessToken() {
  if (!session) return null;
  if (Date.now() < (session.expires_at || 0) - 60_000) return session.access_token;
  if (!session.refresh_token) { saveSession(null); return null; }
  keep(await authCall('token?grant_type=refresh_token', { refresh_token: session.refresh_token }));
  return session?.access_token ?? null;
}

function keep(s) {
  saveSession({
    access_token: s.access_token,
    refresh_token: s.refresh_token || session?.refresh_token,
    expires_at: Date.now() + (s.expires_in || 3600) * 1000,
    email: s.user?.email || session?.email,
  });
}

async function rest(path) {
  const token = await accessToken();
  if (!token) throw new Error(t('Sesi berakhir. Masuk lagi.'));
  const r = await fetch(`${cfg.url}/rest/v1/${path}`, { headers: { apikey: cfg.key, Authorization: `Bearer ${token}` } });
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return r.json();
}

function esc(s) {
  return String(s || '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

/** A song row that plays in the bar instead of leaving the page. */
function songButton(s, extra = '') {
  return `<button class="song" type="button" data-id="${esc(s.id)}" data-title="${esc(s.title || t('Lagu tanpa judul'))}" data-artist="${esc(s.artist || '')}">${extra}<span data-no-i18n>${esc(s.title || t('Lagu tanpa judul'))} — ${esc(s.artist || '')}</span></button>`;
}

/** One delegated listener: any button.song plays itself, any [data-play-list] plays that playlist from the top. */
document.addEventListener('click', (ev) => {
  const one = ev.target.closest?.('button.song');
  if (one && window.UtakoPlay) {
    window.UtakoPlay({ id: one.dataset.id, title: one.dataset.title, artist: one.dataset.artist });
    return;
  }
  const all = ev.target.closest?.('[data-play-list]');
  if (all && window.UtakoPlayList) {
    const id = all.dataset.playList;
    const songs = (window.utakoSongs?.[id] || []);
    if (songs.length) window.UtakoPlayList(songs, 0);
  }
});

async function showLibrary() {
  auth.hidden = true; lib.hidden = false;
  $('#playlists').textContent = t('Memuat…');
  try {
    // songs ride along through playlist_songs' own foreign key: a top-level embed would need one that doesn't exist
    const playlists = await rest('playlists?select=id,name,playlist_songs(song_id,position,songs(id,title,artist,thumbnail_url))&order=created_at');
    window.utakoSongs = {};
    $('#playlists').innerHTML = playlists.length ? playlists.map((p) => {
      const songs = (p.playlist_songs || []).slice().sort((a, b) => a.position - b.position).map((r) => ({
        id: r.song_id,
        title: r.songs?.title || t('Lagu tanpa judul'),
        artist: r.songs?.artist || '',
        thumb: r.songs?.thumbnail_url || `https://i.ytimg.com/vi/${r.song_id}/default.jpg`,
      }));
      window.utakoSongs[p.id] = songs.map(({ id, title, artist }) => ({ id, title, artist }));
      const rows = songs.map((s) => songButton(s, `<img alt="" loading="lazy" src="${esc(s.thumb)}">`)).join('');
      return `<div class="playlist">${songs[0] ? `<img class="playlist-cover" alt="" loading="lazy" src="${esc(songs[0].thumb)}">` : ''}<h3 data-no-i18n>${esc(p.name)}</h3><p class="muted">${esc(songCount(songs.length))}</p>`
        + `<div class="row"><button type="button" data-play-list="${esc(p.id)}">${esc(t('Putar semua'))}</button></div>`
        + `<details><summary class="muted">${esc(t('Lihat lagu'))}</summary>${rows}</details></div>`;
    }).join('') : `<p class="muted">${esc(t('Belum ada playlist. Buat di aplikasi, lalu sinkronkan.'))}</p>`;
    document.dispatchEvent(new CustomEvent('utako:library', { detail: playlists }));

    // listens.song_id has no foreign key to songs, so the names are fetched in a second call
    const listens = await rest('listens?select=started_at,song_id&order=started_at.desc&limit=20');
    const ids = [...new Set(listens.map((l) => l.song_id))];
    const named = ids.length
      ? await rest(`songs?select=id,title,artist&id=in.(${ids.map(encodeURIComponent).join(',')})`)
      : [];
    const byId = new Map(named.map((s) => [s.id, s]));
    $('#listens').innerHTML = listens.length ? listens.map((l) => {
      const s = byId.get(l.song_id) || { id: l.song_id };
      return songButton(s);
    }).join('') : t('Belum ada.');
  } catch (e) {
    $('#playlists').innerHTML = `<p class="error">${esc(e.message)}</p>`;
  }
}

function base64url(bytes) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function startGoogleSignIn() {
  const verifier = base64url(crypto.getRandomValues(new Uint8Array(32)));
  const state = base64url(crypto.getRandomValues(new Uint8Array(32)));
  const challenge = base64url(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))));
  // Fail closed if storage is blocked: the return trip needs this verifier.
  sessionStorage.setItem(OAUTH_KEY, JSON.stringify({ verifier, state, startedAt: Date.now() }));
  const redirect = new URL(location.pathname, location.origin);
  redirect.searchParams.set('oauth_state', state);
  const url = new URL(`${cfg.url}/auth/v1/authorize`);
  url.search = new URLSearchParams({
    provider: 'google', redirect_to: redirect.href,
    code_challenge: challenge, code_challenge_method: 's256',
  }).toString();
  location.assign(url.href);
}

async function finishGoogleSignIn() {
  const url = new URL(location.href);
  const params = url.searchParams;
  const fragment = new URLSearchParams(url.hash.slice(1));
  const code = params.get('code');
  const error = params.get('error_description') || params.get('error') || fragment.get('error_description') || fragment.get('error');
  if (!code && !error && !params.has('oauth_state') && !fragment.has('access_token')) return;
  history.replaceState(null, '', location.pathname);
  let pending;
  try { pending = JSON.parse(sessionStorage.getItem(OAUTH_KEY) || 'null'); }
  finally { sessionStorage.removeItem(OAUTH_KEY); }
  if (!pending?.verifier || !pending.state || params.get('oauth_state') !== pending.state
      || !Number.isFinite(pending.startedAt) || Date.now() - pending.startedAt > 600_000 || pending.startedAt > Date.now()) {
    throw new Error(t('Sesi masuk tidak valid atau kedaluwarsa. Coba lagi.'));
  }
  if (error) throw new Error(error);
  if (!code) throw new Error(t('Google tidak mengembalikan kode masuk. Coba lagi.'));
  const result = await authCall('token?grant_type=pkce', { auth_code: code, code_verifier: pending.verifier });
  if (!result.access_token || !result.refresh_token || !result.user?.id) throw new Error(t('Respons masuk tidak valid.'));
  keep(result);
}

google.addEventListener('click', async () => {
  google.disabled = true;
  say('');
  try { await startGoogleSignIn(); }
  catch (e) { say(e.message, true); google.disabled = false; }
});

$('#sync').addEventListener('click', showLibrary);

$('#signOut').addEventListener('click', async () => {
  const token = session?.access_token;
  if (token) {
    try {
      await fetch(`${cfg.url}/auth/v1/logout`, { method: 'POST', headers: { apikey: cfg.key, Authorization: `Bearer ${token}` } });
    } catch { /* the local copy goes either way */ }
  }
  saveSession(null);
  window.utakoSongs = {};
  document.dispatchEvent(new CustomEvent('utako:library', { detail: [] }));
  lib.hidden = true; auth.hidden = false;
  google.disabled = false;
  say('');
});

// bfcache restores the disabled button when returning from a cancelled provider page.
window.addEventListener('pageshow', () => { google.disabled = false; });

try { await finishGoogleSignIn(); }
catch (e) { say(e.message, true); }
if (session) showLibrary();
