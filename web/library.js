// The account page: sign in, then the playlists and the last songs heard, as the phone synced them.
// The session lives in sessionStorage only: closing the tab signs the browser out, and nothing outlives it.
const cfg = window.UTAKO_SUPABASE;
const KEY = 'utako.session';
const $ = (s) => document.querySelector(s);

const auth = $('#auth'), lib = $('#library'), form = $('#authForm'), status = $('#status');
let session = loadSession();
let registering = false;

function loadSession() {
  try { return JSON.parse(sessionStorage.getItem(KEY) || 'null'); } catch { return null; }
}
function saveSession(s) {
  session = s;
  try { s ? sessionStorage.setItem(KEY, JSON.stringify(s)) : sessionStorage.removeItem(KEY); } catch { /* private window */ }
}
function say(text, bad = false) {
  status.textContent = text || '';
  status.className = bad ? 'error' : '';
}

async function authCall(path, body) {
  const r = await fetch(`${cfg.url}/auth/v1/${path}`, {
    method: 'POST',
    headers: { apikey: cfg.key, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  const text = await r.text();
  if (!r.ok) throw new Error(JSON.parse(text)?.msg || `HTTP ${r.status}`);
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
  if (!token) throw new Error('Sesi berakhir. Masuk lagi.');
  const r = await fetch(`${cfg.url}/rest/v1/${path}`, { headers: { apikey: cfg.key, Authorization: `Bearer ${token}` } });
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return r.json();
}

function esc(s) {
  return String(s || '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}
const songHref = (id) => `/${encodeURIComponent(id)}`;

/** A song row that plays in the bar instead of leaving the page. */
function songButton(s, extra = '') {
  return `<button class="song" type="button" data-id="${esc(s.id)}" data-title="${esc(s.title || s.id)}" data-artist="${esc(s.artist || '')}">${extra}<span>${esc(s.title || s.id)} — ${esc(s.artist || '')}</span></button>`;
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
  $('#playlists').textContent = 'Memuat…';
  try {
    // songs ride along through playlist_songs' own foreign key: a top-level embed would need one that doesn't exist
    const playlists = await rest('playlists?select=id,name,playlist_songs(song_id,position,songs(id,title,artist,thumbnail_url))&order=created_at');
    window.utakoSongs = {};
    $('#playlists').innerHTML = playlists.length ? playlists.map((p) => {
      const songs = (p.playlist_songs || []).slice().sort((a, b) => a.position - b.position).map((r) => ({
        id: r.song_id,
        title: r.songs?.title || r.song_id,
        artist: r.songs?.artist || '',
        thumb: r.songs?.thumbnail_url || `https://i.ytimg.com/vi/${r.song_id}/default.jpg`,
      }));
      window.utakoSongs[p.id] = songs.map(({ id, title, artist }) => ({ id, title, artist }));
      const rows = songs.map((s) => songButton(s, `<img alt="" loading="lazy" src="${esc(s.thumb)}">`)).join('');
      return `<div class="playlist"><h3>${esc(p.name)}</h3><p class="muted">${songs.length} lagu</p>`
        + `<div class="row"><button type="button" data-play-list="${esc(p.id)}">Putar semua</button></div>`
        + `<details><summary class="muted">Lihat lagu</summary>${rows}</details></div>`;
    }).join('') : '<p class="muted">Belum ada playlist. Buat di aplikasi, lalu sinkronkan.</p>';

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
    }).join('') : 'Belum ada.';
  } catch (e) {
    $('#playlists').innerHTML = `<p class="error">${esc(e.message)}</p>`;
  }
}

form.addEventListener('submit', async (ev) => {
  ev.preventDefault();
  say('');
  try {
    if (registering) {
      const up = await authCall('signup', { email: $('#email').value.trim(), password: $('#password').value });
      if (!up.access_token) { say('Cek email untuk tautan konfirmasi, lalu masuk.'); return; }
    }
    keep(await authCall('token?grant_type=password', { email: $('#email').value.trim(), password: $('#password').value }));
    say('');
    showLibrary();
  } catch (e) { say(e.message, true); }
});

$('#switch').addEventListener('click', () => {
  registering = !registering;
  $('#authTitle').textContent = registering ? 'Buat akun' : 'Masuk';
  $('#submit').textContent = registering ? 'Buat akun' : 'Masuk';
  $('#switch').textContent = registering ? 'Sudah punya akun' : 'Buat akun';
  $('#password').autocomplete = registering ? 'new-password' : 'current-password';
  say('');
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
  lib.hidden = true; auth.hidden = false;
  form.reset();
});

if (session) showLibrary(); else say('');
