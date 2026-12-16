/*
 * The web player: YouTube's embedded IFrame player, so a song link plays here instead of opening a new tab.
 * The player stays in the page to serve audio, never shown; the bar shows a round spinning cover instead.
 * Nothing is extracted or proxied: YouTube itself serves the audio, as it does on youtube.com.
 */
(() => {
  const t = window.UtakoI18n?.t || (text => text);
  const API_SRC = 'https://www.youtube.com/iframe_api';
  let apiPromise = null;
  /** The player once it is ready; while it is being made, the promise of it, so a second tap doesn't make another. */
  let player = null;
  let making = null;
  let queue = [];
  let index = 0;
  let ticker = null;
  let scrubbing = false;

  const bar = document.createElement('div');
  bar.id = 'utako-player';
  bar.hidden = true;
  bar.innerHTML = `
    <div class="ut-progress"><input id="ut-seek" type="range" min="0" max="100" value="0" step="0.1" aria-label="Progres lagu" disabled></div>
    <div class="ut-bar">
      <div class="ut-now">
        <span class="ut-thumb" aria-hidden="true"><img id="ut-thumb" alt=""></span>
        <div class="ut-text"><strong id="ut-title">Pilih lagu untuk diputar</strong><span id="ut-artist">Musik dari YouTube · Utako Web</span></div>
      </div>
      <div class="ut-buttons">
        <button id="ut-prev" type="button" title="Lagu sebelumnya" aria-label="Lagu sebelumnya" data-icon="prev"></button>
        <button id="ut-play" type="button" title="Putar atau jeda" aria-label="Putar atau jeda" data-icon="play"></button>
        <button id="ut-next" type="button" title="Lagu berikutnya" aria-label="Lagu berikutnya" data-icon="next"></button>
      </div>
      <label class="ut-volume"><span class="ut-volume-icon" data-icon="volume" aria-hidden="true"></span>Volume<input id="ut-volume" type="range" min="0" max="100" value="70" aria-label="Volume musik" disabled></label>
    </div>
    <div id="ut-video"></div>`;
  window.UtakoI18n?.apply(bar);
  window.UtakoIcons?.apply(bar);
  if (document.body.classList.contains('music-shell')) {
    bar.hidden = false;
    bar.querySelectorAll('.ut-buttons button').forEach(button => { button.disabled = true; });
  }
  const mount = () => { if (!bar.isConnected) document.body.appendChild(bar); };
  document.addEventListener('DOMContentLoaded', mount);
  if (document.readyState !== 'loading') mount();

  const seek = bar.querySelector('#ut-seek');
  const thumb = bar.querySelector('.ut-thumb');
  const thumbImage = bar.querySelector('#ut-thumb');

  function setThumb(id) {
    const sizes = id ? ['mqdefault', 'hqdefault', 'default'].map(size => `https://i.ytimg.com/vi/${encodeURIComponent(id)}/${size}.jpg`) : [];
    let attempt = 0;
    thumb.classList.remove('loaded');
    thumbImage.onload = () => thumb.classList.add('loaded');
    thumbImage.onerror = () => {
      attempt += 1;
      if (sizes[attempt]) thumbImage.src = sizes[attempt];
      else { thumbImage.removeAttribute('src'); thumb.classList.remove('loaded'); }
    };
    if (sizes.length) thumbImage.src = sizes[0];
    else thumbImage.removeAttribute('src');
  }

  function resetProgress() {
    scrubbing = false;
    seek.max = '100';
    seek.value = '0';
    seek.disabled = true;
  }

  function tick() {
    if (!player) return;
    const duration = player.getDuration?.() || 0;
    if (!(duration > 0)) return;
    seek.max = String(duration);
    seek.disabled = false;
    if (!scrubbing) seek.value = String(Math.min(player.getCurrentTime?.() || 0, duration));
  }

  function setActive(active) {
    bar.classList.toggle('playing', active);
    bar.querySelector('#ut-play').innerHTML = window.UtakoIcons?.get(active ? 'pause' : 'play') || '';
    clearInterval(ticker);
    ticker = null;
    if (active) { tick(); ticker = setInterval(tick, 500); }
  }

  function loadApi() {
    if (apiPromise) return apiPromise;
    apiPromise = new Promise((resolve, reject) => {
      if (window.YT && window.YT.Player) return resolve(window.YT);
      const script = document.createElement('script');
      script.src = API_SRC;
      script.onerror = () => reject(new Error(t('YouTube player tidak bisa dimuat')));
      window.onYouTubeIframeAPIReady = () => resolve(window.YT);
      document.head.appendChild(script);
      setTimeout(() => { if (!window.YT?.Player) reject(new Error(t('YouTube player tidak merespons'))); }, 12_000);
    });
    return apiPromise;
  }

  function label() {
    const s = queue[index];
    bar.querySelector('#ut-title').textContent = s?.title || t('Lagu Utako');
    bar.querySelector('#ut-artist').textContent = s?.artist || 'YouTube';
    bar.querySelector('#ut-prev').disabled = index <= 0;
    bar.querySelector('#ut-next').disabled = index >= queue.length - 1;
    setThumb(s?.id);
    document.dispatchEvent(new CustomEvent('utako:play', { detail: s }));
  }

  /** The player, made once and then fed new ids: a fresh one per song would pile up iframes. */
  function ensurePlayer(videoId) {
    if (player) return Promise.resolve(player);
    if (making) return making;
    making = (async () => {
      const YT = await loadApi();
      const host = bar.querySelector('#ut-video');
      const el = document.createElement('div');
      host.appendChild(el);
      let settled = false;
      const made = await new Promise((resolve, reject) => {
        const p = new YT.Player(el, {
          width: '100%',
          height: '100%',
          videoId,
          playerVars: { autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1 },
          events: {
            onReady: () => { settled = true; resolve(p); },
            onStateChange: (e) => {
              const state = e.data;
              if (state === YT.PlayerState.ENDED) { setActive(false); next(); return; }
              setActive(state === YT.PlayerState.PLAYING || state === YT.PlayerState.BUFFERING);
            },
            onError: () => {
              const notice = document.querySelector('#notice');
              if (notice) notice.textContent = t('Lagu ini tidak bisa diputar di browser. Coba buka aplikasi Utako.');
              setActive(false);
              // a removed or blocked video: move on instead of stopping the whole list
              if (queue.length > 1) setTimeout(next, 800);
            },
          },
        });
        setTimeout(() => { if (!settled) { el.remove(); reject(new Error(t('YouTube player tidak merespons'))); } }, 12_000);
      });
      player = made;
      made.setVolume?.(Number(bar.querySelector('#ut-volume').value));
      bar.querySelector('#ut-volume').disabled = false;
      bar.querySelector('#ut-play').disabled = false;
      return made;
    })().finally(() => { making = null; });
    return making;
  }

  async function start(at) {
    if (!queue.length) return;
    index = Math.max(0, Math.min(at, queue.length - 1));
    bar.hidden = false;
    document.body.classList.add('has-player');
    setActive(false);
    resetProgress();
    label();
    const song = queue[index];
    try {
      const fresh = !player;
      const p = await ensurePlayer(song.id);
      // a player just made already has the id; only a reused one is moved on
      if (!fresh && p.loadVideoById) p.loadVideoById(song.id);
    } catch (e) {
      const notice = document.querySelector('#notice');
      if (notice) notice.textContent = e.message;
    }
  }

  function next() { if (index < queue.length - 1) start(index + 1); }
  function prev() { if (index > 0) start(index - 1); }
  function toggle() {
    if (!player) return;
    const state = player.getPlayerState?.();
    if (state === 1) player.pauseVideo(); else player.playVideo();
  }

  // the bar is made but not yet in the page: its buttons are found inside it, not through the document
  bar.querySelector('#ut-play').addEventListener('click', toggle);
  bar.querySelector('#ut-next').addEventListener('click', next);
  bar.querySelector('#ut-prev').addEventListener('click', prev);
  bar.querySelector('#ut-volume').addEventListener('input', event => player?.setVolume?.(Number(event.target.value)));
  seek.addEventListener('input', () => { scrubbing = true; });
  seek.addEventListener('change', () => {
    scrubbing = false;
    if (player && !seek.disabled) player.seekTo?.(Number(seek.value), true);
    tick();
  });
  seek.addEventListener('pointerup', () => { scrubbing = false; });

  /** Plays one song; [song] is {id, title, artist}. */
  const valid = song => song && /^[A-Za-z0-9_-]{11}$/.test(song.id);
  window.UtakoPlay = (song) => { if (valid(song)) { queue = [song]; start(0); } };
  /** Plays a list from [at], in order; [songs] are {id, title, artist}. */
  window.UtakoPlayList = (songs, at = 0) => { if (Array.isArray(songs)) { queue = songs.filter(valid); start(Number.isFinite(at) ? at : 0); } };
})();
