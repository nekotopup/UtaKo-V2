import { SpotifySession, callbackUrl, loadContent, playbackRequest } from './spotify.mjs';

const $ = id => document.getElementById(id);
const storage = {
  getItem: key => sessionStorage.getItem(key),
  setItem: (key, value) => sessionStorage.setItem(key, value),
  removeItem: key => sessionStorage.removeItem(key),
};
const session = new SpotifySession(storage);
let player = null;
let deviceId = '';
let content = null;
let state = null;
let stateAt = 0;
let importController = null;
let busy = false;
let connecting = false;
let generation = 0;
let sdkPromise;

function message(text, error = false) {
  $('message').textContent = text;
  $('message').classList.toggle('error', error);
}

function connection(text, error = false) {
  $('connection').textContent = text;
  $('connection').classList.toggle('error', error);
}

function clock(ms) {
  const seconds = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

function controls() {
  const signedIn = session.signedIn;
  const ready = signedIn && Boolean(deviceId) && !busy;
  const disallows = state?.disallows ?? {};
  $('login').hidden = signedIn;
  $('login').disabled = false;
  $('client-id').disabled = signedIn;
  $('logout').hidden = !signedIn;
  $('import').disabled = !signedIn;
  $('reconnect').hidden = !signedIn || Boolean(deviceId) || connecting;
  $('toggle').disabled = !ready || !state || (state.paused ? disallows.resuming : disallows.pausing);
  $('toggle').textContent = state?.paused === false ? 'Jeda' : 'Putar';
  $('previous').disabled = !ready || !state || Boolean(disallows.skipping_prev);
  $('next').disabled = !ready || !state || Boolean(disallows.skipping_next);
  $('seek').disabled = !ready || !state || Boolean(disallows.seeking);
  $('volume').disabled = !ready;
  for (const button of $('tracks').querySelectorAll('button')) {
    button.disabled = !ready || button.dataset.unavailable === 'true';
  }
}

function showState(value) {
  state = value;
  stateAt = Date.now();
  const track = state?.track_window?.current_track;
  $('now-title').textContent = track?.name ?? 'Belum ada lagu';
  $('now-artist').textContent = track?.artists?.map(artist => artist.name).join(', ') || 'Pilih lagu setelah player siap.';
  const image = track?.album?.images?.find(image => {
    try { const url = new URL(image.url); return url.protocol === 'https:' && (url.hostname === 'i.scdn.co' || url.hostname.endsWith('.scdn.co')); }
    catch { return false; }
  });
  $('cover').hidden = !image;
  if (image) $('cover').src = image.url;
  else $('cover').removeAttribute('src');
  const id = /^spotify:track:([A-Za-z0-9]{22})$/.exec(track?.uri ?? '')?.[1];
  $('now-link').hidden = !id;
  if (id) $('now-link').href = `https://open.spotify.com/track/${id}`;
  else $('now-link').removeAttribute('href');
  $('seek').max = Math.max(1, state?.duration ?? 0);
  updateTime();
  controls();
}

function updateTime() {
  const position = state ? Math.min(state.duration, state.position + (state.paused ? 0 : Date.now() - stateAt)) : 0;
  if (document.activeElement !== $('seek')) $('seek').value = position;
  $('time').textContent = `${clock(position)} / ${clock(state?.duration ?? 0)}`;
  $('seek').setAttribute('aria-valuetext', $('time').textContent);
}

function stopPlayer() {
  generation++;
  player?.disconnect();
  player = null;
  deviceId = '';
  connecting = false;
  busy = false;
  showState(null);
}

function clearCollection() {
  importController?.abort();
  importController = null;
  content = null;
  $('tracks').replaceChildren();
  $('collection').hidden = true;
}

function report(error) {
  if (error?.name === 'AbortError') return;
  message(error?.message || 'Operasi gagal. Coba lagi.', true);
  if (!session.signedIn) {
    stopPlayer();
    clearCollection();
    connection('Sesi berakhir. Login lagi.', true);
  }
}

function sdk() {
  if (window.Spotify?.Player) return Promise.resolve();
  if (sdkPromise) return sdkPromise;
  sdkPromise = new Promise((resolve, reject) => {
    const script = document.createElement('script');
    const timer = setTimeout(() => fail(), 20_000);
    function fail() {
      clearTimeout(timer);
      script.remove();
      delete window.onSpotifyWebPlaybackSDKReady;
      sdkPromise = null;
      reject(new Error('SDK Spotify gagal dimuat. Periksa koneksi, izin browser, atau pemblokir konten.'));
    }
    window.onSpotifyWebPlaybackSDKReady = () => {
      clearTimeout(timer);
      delete window.onSpotifyWebPlaybackSDKReady;
      resolve();
    };
    script.src = 'https://sdk.scdn.co/spotify-player.js';
    script.onerror = fail;
    document.head.append(script);
  });
  return sdkPromise;
}

async function connect() {
  stopPlayer();
  const current = generation;
  connecting = true;
  connection('Menyiapkan perangkat browser Spotify…');
  controls();
  try {
    await session.token();
    await sdk();
    if (current !== generation || !session.signedIn) return;
    const instance = new window.Spotify.Player({
      name: 'Utako Web Player', volume: Number($('volume').value), enableMediaSession: true,
      getOAuthToken: callback => {
        session.token().then(token => {
          if (current === generation) callback(token);
        }).catch(error => { if (current === generation) report(error); });
      },
    });
    player = instance;
    const listen = (event, handler) => instance.addListener(event, value => {
      if (current === generation) handler(value);
    });
    listen('ready', ({ device_id }) => {
      deviceId = device_id;
      connecting = false;
      connection('Player browser siap. Pilih lagu untuk mulai; perangkat lain tidak diambil alih otomatis.');
      controls();
    });
    listen('not_ready', () => {
      deviceId = '';
      connecting = false;
      showState(null);
      connection('Perangkat browser tidak tersedia. Sambungkan ulang player.', true);
      controls();
    });
    listen('player_state_changed', showState);
    listen('autoplay_failed', () => message('Autoplay diblokir browser. Ketuk Putar atau pilih lagu lagi.', true));
    const errors = {
      initialization_error: 'Browser tidak dapat memulai Spotify DRM. Gunakan browser terbaru dengan protected content/Encrypted Media aktif.',
      authentication_error: 'Autentikasi SDK ditolak. Keluar lalu login lagi dengan izin yang diminta.',
      account_error: 'Pemutaran membutuhkan akun Spotify Premium yang didukung dan masuk allowlist aplikasi.',
    };
    for (const [event, text] of Object.entries(errors)) {
      listen(event, () => { stopPlayer(); connection(text, true); message(text, true); controls(); });
    }
    listen('playback_error', () => message('Spotify gagal memutar lagu ini. Periksa ketersediaan wilayah dan coba lagu lain.', true));
    const timeout = setTimeout(() => {
      if (current === generation && !deviceId) {
        stopPlayer();
        connection('Perangkat browser belum siap. Periksa DRM/koneksi lalu sambungkan ulang.', true);
        controls();
      }
    }, 20_000);
    const connected = await instance.connect();
    if (current !== generation) { clearTimeout(timeout); return; }
    if (!connected) { clearTimeout(timeout); throw new Error('SDK tidak tersambung. Coba sambungkan ulang player.'); }
  } catch (error) {
    if (current === generation) {
      stopPlayer();
      connection('Player belum siap.', true);
      report(error);
    }
  }
}

function renderCollection() {
  $('collection-title').textContent = content.name;
  $('collection-link').href = content.href;
  const unavailable = content.entries.filter(entry => !entry.uri).length;
  $('count').textContent = `${content.entries.length} entri · ${unavailable} tidak tersedia · urutan asli Spotify`;
  const fragment = document.createDocumentFragment();
  for (const entry of content.entries) {
    const li = document.createElement('li');
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'track';
    button.dataset.position = entry.position;
    button.dataset.unavailable = String(!entry.uri);
    button.setAttribute('aria-label', `Putar ${entry.position + 1}. ${entry.name}`);
    const number = document.createElement('span');
    number.className = 'track-number';
    number.textContent = entry.position + 1;
    const info = document.createElement('span');
    info.className = 'track-info';
    const title = document.createElement('strong');
    title.textContent = entry.name;
    const artist = document.createElement('small');
    artist.textContent = entry.uri ? entry.artists : `${entry.artists ? `${entry.artists} · ` : ''}Tidak tersedia / bukan lagu yang dapat diputar`;
    info.append(title, artist);
    const duration = document.createElement('span');
    duration.className = 'track-duration';
    duration.textContent = clock(entry.duration);
    button.append(number, info, duration);
    li.append(button);
    fragment.append(li);
  }
  $('tracks').replaceChildren(fragment);
  $('collection').hidden = false;
  controls();
}

// Keep activation in the synchronous click path, before token/API awaits on mobile.
function action(work) {
  if (!player || !deviceId || busy) return;
  const instance = player;
  const current = generation;
  busy = true;
  controls();
  let activation;
  try { activation = instance.activateElement(); }
  catch (error) { busy = false; controls(); report(error); return; }
  Promise.resolve(activation).then(() => {
    if (current !== generation) return;
    return work(instance);
  }).catch(error => { if (current === generation) report(error); }).finally(() => {
    if (current === generation) { busy = false; controls(); }
  });
}

$('login-form').addEventListener('submit', event => {
  event.preventDefault();
  $('login').disabled = true;
  session.authorize($('client-id').value.trim(), location.href).then(url => location.assign(url)).catch(error => {
    report(error);
    $('login').disabled = false;
  });
});
$('logout').addEventListener('click', () => {
  stopPlayer();
  session.logout();
  clearCollection();
  connection('Sesi lokal dihapus. Izin akun dapat dicabut di pengaturan Spotify.');
  message('');
  $('client-id').value = '';
  controls();
});
$('reconnect').addEventListener('click', connect);
$('import-form').addEventListener('submit', async event => {
  event.preventDefault();
  clearCollection();
  const controller = new AbortController();
  importController = controller;
  message('Memuat seluruh daftar dari Spotify…');
  try {
    const loaded = await loadContent(session, $('spotify-link').value, controller.signal);
    controller.signal.throwIfAborted();
    content = loaded;
    renderCollection();
    message(loaded.entries.length ? 'Daftar lengkap dimuat. Pilih lagu saat player siap.' : 'Daftar Spotify ini kosong.');
  } catch (error) {
    if (!controller.signal.aborted) report(error);
  }
});
$('tracks').addEventListener('click', event => {
  const button = event.target.closest('button[data-position]');
  if (!button || button.disabled || !content) return;
  const selected = content;
  const entry = selected.entries[Number(button.dataset.position)];
  action(async () => {
    const request = playbackRequest(selected, entry, deviceId);
    await session.api(request.path, { method: 'PUT', body: request.body });
    message('Permintaan putar dikirim ke perangkat browser ini.');
  });
});
$('toggle').addEventListener('click', () => action(instance => state?.paused ? instance.resume() : instance.pause()));
$('previous').addEventListener('click', () => action(instance => instance.previousTrack()));
$('next').addEventListener('click', () => action(instance => instance.nextTrack()));
$('seek').addEventListener('input', () => {
  $('time').textContent = `${clock(Number($('seek').value))} / ${clock(state?.duration ?? 0)}`;
});
$('seek').addEventListener('change', () => action(instance => instance.seek(Number($('seek').value))));
$('volume').addEventListener('change', () => action(instance => instance.setVolume(Number($('volume').value))));

async function init() {
  // Strip OAuth query before loading any third-party resources or reporting errors.
  const incoming = location.href;
  const params = new URL(incoming).searchParams;
  const isCallback = params.has('code') || params.has('error') || params.has('state');
  if (isCallback) history.replaceState(null, '', location.pathname);
  try {
    $('callback').textContent = callbackUrl(location.href);
    if (!globalThis.crypto?.subtle) throw new Error('Browser membutuhkan secure context dan Web Crypto untuk login.');
    if (isCallback) await session.finish(incoming);
    $('client-id').value = session.clientId;
    controls();
    if (session.signedIn) await connect();
  } catch (error) {
    controls();
    report(error);
  }
}

setInterval(updateTime, 1000);
setInterval(async () => {
  if (!player || !deviceId || document.hidden) return;
  const current = generation;
  try { const next = await player.getCurrentState(); if (current === generation) showState(next); }
  catch { /* SDK lifecycle events provide reconnect/error status. */ }
}, 10_000);
window.addEventListener('pagehide', () => { stopPlayer(); importController?.abort(); });
window.addEventListener('pageshow', event => { if (event.persisted && session.signedIn) connect(); });
init();
