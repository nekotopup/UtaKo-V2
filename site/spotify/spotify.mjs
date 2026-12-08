const API = 'https://api.spotify.com/v1/';
const TOKEN = 'https://accounts.spotify.com/api/token';
const SESSION = 'utako.spotify.session';
const PENDING = 'utako.spotify.pending';
const SCOPES = 'streaming user-read-private user-read-email user-modify-playback-state playlist-read-private playlist-read-collaborative';
const ID = /^[A-Za-z0-9]{22}$/;
const CLIENT = /^[a-f0-9]{32}$/i;

export function callbackUrl(value) {
  const url = new URL(value);
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && ['127.0.0.1', '[::1]'].includes(url.hostname))) {
    throw new Error('Gunakan HTTPS atau HTTP loopback numerik (127.0.0.1), bukan file:// atau localhost.');
  }
  return url.origin + url.pathname;
}

export function parseLink(value) {
  let parts;
  if (value.startsWith('spotify:')) {
    parts = value.split(':').slice(1);
  } else {
    const url = new URL(value);
    if (url.origin !== 'https://open.spotify.com' || url.username || url.password) throw new Error('Gunakan link resmi open.spotify.com.');
    parts = url.pathname.replace(/^\/intl-[a-z-]+\//i, '/').split('/').filter(Boolean);
  }
  const [type, id] = parts;
  if (parts.length !== 2 || !['track', 'album', 'playlist'].includes(type) || !ID.test(id)) {
    throw new Error('Masukkan link/URI track, album, atau playlist Spotify lengkap. Link pendek tidak didukung.');
  }
  return { type, id, uri: `spotify:${type}:${id}` };
}

export function apiUrl(path) {
  const url = new URL(path, API);
  if (url.origin !== 'https://api.spotify.com' || !url.pathname.startsWith('/v1/') || url.username || url.password || url.hash) {
    throw new Error('URL API Spotify tidak valid.');
  }
  return url.href;
}

function base64url(bytes) {
  return btoa(String.fromCharCode(...bytes)).replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
}

export async function challenge(verifier, cryptoApi = globalThis.crypto) {
  return base64url(new Uint8Array(await cryptoApi.subtle.digest('SHA-256', new TextEncoder().encode(verifier))));
}

function read(storage, key) {
  try { return JSON.parse(storage.getItem(key) || 'null'); }
  catch { return null; }
}

function remove(storage, key) {
  try { storage.removeItem(key); } catch { /* Storage may be blocked. */ }
}

function failure(status, body, retryAfter) {
  let message = `Spotify HTTP ${status}.`;
  if (status === 401) message = 'Sesi Spotify berakhir. Login lagi.';
  if (status === 403) message = 'Akses Spotify ditolak. Periksa Premium, allowlist aplikasi, dan izin playlist (milik sendiri/kolaborasi).';
  if (status === 404) message = 'Konten atau perangkat Spotify tidak tersedia. Sambungkan player lagi.';
  if (status === 429) {
    const quota = (body?.error?.reason ?? body?.reason) === 'QUOTA_EXCEEDED';
    const seconds = Number(retryAfter);
    message = quota ? 'Kuota developer Spotify habis. Coba lagi setelah kuota tersedia.' : 'Terlalu banyak permintaan ke Spotify.';
    if (retryAfter && Number.isFinite(seconds) && seconds >= 0) message += ` Tunggu ${seconds} detik.`;
  }
  return Object.assign(new Error(message), { status });
}

export class SpotifySession {
  constructor(storage, fetcher = globalThis.fetch, cryptoApi = globalThis.crypto) {
    this.storage = storage;
    this.fetcher = fetcher;
    this.crypto = cryptoApi;
    this.controller = new AbortController();
    const saved = read(storage, SESSION);
    this.clientId = CLIENT.test(saved?.clientId ?? '') ? saved.clientId : '';
    this.refreshToken = this.clientId && typeof saved?.refreshToken === 'string' ? saved.refreshToken : '';
    this.accessToken = '';
    this.expiresAt = 0;
    this.refreshing = null;
  }

  get signedIn() { return Boolean(this.refreshToken); }

  logout() {
    this.controller.abort();
    this.controller = new AbortController();
    this.clientId = this.refreshToken = this.accessToken = '';
    this.expiresAt = 0;
    this.refreshing = null;
    remove(this.storage, SESSION);
    remove(this.storage, PENDING);
  }

  async authorize(clientId, location) {
    if (!CLIENT.test(clientId)) throw new Error('Client ID harus berisi 32 karakter heksadesimal, bukan Client Secret.');
    const redirect = callbackUrl(location);
    this.logout();
    const controller = this.controller;
    const verifier = base64url(this.crypto.getRandomValues(new Uint8Array(64)));
    const state = base64url(this.crypto.getRandomValues(new Uint8Array(32)));
    const codeChallenge = await challenge(verifier, this.crypto);
    controller.signal.throwIfAborted();
    try {
      this.storage.setItem(PENDING, JSON.stringify({ clientId, redirect, verifier, state, created: Date.now() }));
    } catch { throw new Error('sessionStorage diblokir. Izinkan penyimpanan sesi untuk login.'); }
    const url = new URL('https://accounts.spotify.com/authorize');
    url.search = new URLSearchParams({ client_id: clientId, response_type: 'code', redirect_uri: redirect,
      code_challenge_method: 'S256', code_challenge: codeChallenge, state, scope: SCOPES });
    return url.href;
  }

  async finish(location) {
    const url = new URL(location);
    const pending = read(this.storage, PENDING);
    remove(this.storage, PENDING); // A callback can be consumed only once, including denied/invalid callbacks.
    const state = url.searchParams.get('state');
    const age = Date.now() - pending?.created;
    if (!pending || !state || url.searchParams.getAll('state').length !== 1 || state !== pending.state ||
        !Number.isFinite(age) || age < 0 || age > 600_000 || pending.redirect !== callbackUrl(location) ||
        !CLIENT.test(pending.clientId) || !/^[\w.-]{43,128}$/.test(pending.verifier)) {
      throw new Error('Callback login tidak valid/kedaluwarsa. Mulai login lagi dari tab ini.');
    }
    if (url.searchParams.has('error')) throw new Error('Login Spotify dibatalkan atau ditolak.');
    const code = url.searchParams.get('code');
    if (!code || url.searchParams.getAll('code').length !== 1) throw new Error('Kode login Spotify tidak valid.');
    this.clientId = pending.clientId;
    await this.exchange({ grant_type: 'authorization_code', code, redirect_uri: pending.redirect, code_verifier: pending.verifier });
  }

  async exchange(fields) {
    const controller = this.controller;
    const response = await this.fetcher(TOKEN, {
      method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ ...fields, client_id: this.clientId }),
      signal: controller.signal, redirect: 'error', referrerPolicy: 'no-referrer',
    });
    controller.signal.throwIfAborted();
    if (!response.ok) {
      if ([400, 401].includes(response.status)) this.logout();
      throw failure(response.status);
    }
    const token = await response.json();
    controller.signal.throwIfAborted();
    const refresh = token.refresh_token || this.refreshToken;
    if (typeof token.access_token !== 'string' || !token.access_token || typeof refresh !== 'string' || !refresh ||
        !Number.isFinite(token.expires_in) || token.expires_in <= 0) throw new Error('Respons token Spotify tidak valid. Login lagi.');
    try { this.storage.setItem(SESSION, JSON.stringify({ clientId: this.clientId, refreshToken: refresh })); }
    catch { this.logout(); throw new Error('Tidak bisa menyimpan sesi. Izinkan sessionStorage lalu login lagi.'); }
    this.accessToken = token.access_token;
    this.refreshToken = refresh;
    this.expiresAt = Date.now() + token.expires_in * 1000;
    return this.accessToken;
  }

  token() {
    if (this.accessToken && Date.now() < this.expiresAt - 60_000) return Promise.resolve(this.accessToken);
    if (!this.signedIn) return Promise.reject(new Error('Login Spotify terlebih dahulu.'));
    if (!this.refreshing) {
      const task = this.exchange({ grant_type: 'refresh_token', refresh_token: this.refreshToken });
      this.refreshing = task;
      task.finally(() => { if (this.refreshing === task) this.refreshing = null; }).catch(() => {});
    }
    return this.refreshing;
  }

  async api(path, { method = 'GET', body, signal } = {}) {
    const url = apiUrl(path); // Validate before requesting credentials, including pagination URLs.
    const controller = this.controller;
    const combined = signal ? AbortSignal.any([controller.signal, signal]) : controller.signal;
    for (let attempt = 0; attempt < 2; attempt++) {
      const token = await this.token();
      combined.throwIfAborted();
      const response = await this.fetcher(url, { method, signal: combined, redirect: 'error', referrerPolicy: 'no-referrer',
        headers: { Authorization: `Bearer ${token}`, ...(body ? { 'Content-Type': 'application/json' } : {}) },
        ...(body ? { body: JSON.stringify(body) } : {}),
      });
      combined.throwIfAborted();
      if (response.status === 401 && attempt === 0) {
        if (this.accessToken === token) this.accessToken = '';
        continue;
      }
      if (!response.ok) {
        const detail = await response.json().catch(() => null);
        combined.throwIfAborted();
        if (response.status === 401) this.logout();
        throw failure(response.status, detail, response.headers.get('Retry-After'));
      }
      if (response.status === 204) return null;
      const data = await response.json();
      combined.throwIfAborted();
      return data;
    }
  }
}

async function allItems(session, first, signal) {
  const items = [];
  const seen = new Set();
  let next = first;
  let expected;
  while (next) {
    const url = apiUrl(next);
    if (seen.has(url)) throw new Error('Pagination Spotify berulang. Daftar belum lengkap.');
    seen.add(url);
    const page = await session.api(url, { signal });
    if (!Array.isArray(page?.items) || !Number.isInteger(page.total) || page.total < 0) throw new Error('Respons daftar Spotify tidak valid.');
    if (expected !== undefined && expected !== page.total) throw new Error('Daftar berubah saat dimuat. Buka ulang link.');
    expected = page.total;
    items.push(...page.items);
    next = page.next;
    if (next !== null && typeof next !== 'string') throw new Error('Pagination Spotify tidak valid.');
  }
  if (items.length !== expected) throw new Error('Daftar Spotify belum lengkap. Buka ulang link.');
  return items;
}

export async function loadContent(session, link, signal) {
  const { type, id, uri } = parseLink(link.trim());
  const data = await session.api(`${type}s/${id}`, { signal });
  let entries;
  if (type === 'track') entries = [data];
  else {
    // ponytail: Development Mode 2026 endpoints only; upgrade here if Spotify changes its API again.
    const raw = await allItems(session, `${type}s/${id}/${type === 'playlist' ? 'items' : 'tracks'}?limit=50`, signal);
    if (type === 'playlist' && data.snapshot_id) {
      const latest = await session.api(`playlists/${id}`, { signal });
      if (latest.snapshot_id !== data.snapshot_id) throw new Error('Playlist berubah saat dimuat. Buka ulang link.');
    }
    entries = type === 'playlist' ? raw.map(entry => entry?.is_local ? { ...entry.item, is_local: true } : entry?.item) : raw;
  }
  return {
    type, uri, name: typeof data.name === 'string' ? data.name : 'Konten Spotify',
    href: `https://open.spotify.com/${type}/${id}`,
    entries: entries.map((item, position) => {
      const playable = item?.type === 'track' && /^spotify:track:[A-Za-z0-9]{22}$/.test(item.uri ?? '') &&
        !item.is_local && item.is_playable !== false && !item.restrictions?.reason;
      return { position, uri: playable ? item.uri : null,
        name: typeof item?.name === 'string' ? item.name : 'Lagu tidak tersedia',
        artists: (item?.artists ?? []).map(artist => artist.name).filter(name => typeof name === 'string').join(', '),
        duration: Number.isFinite(item?.duration_ms) ? item.duration_ms : 0,
      };
    }),
  };
}

export function playbackRequest(content, entry, deviceId) {
  if (!deviceId || !entry?.uri || !Number.isInteger(entry.position) || entry.position < 0) throw new Error('Lagu atau perangkat belum siap.');
  return {
    path: `me/player/play?${new URLSearchParams({ device_id: deviceId })}`,
    body: content.type === 'track' ? { uris: [entry.uri] } : { context_uri: content.uri, offset: { position: entry.position } },
  };
}
