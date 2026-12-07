/*
 * The web player: YouTube's embedded IFrame player, so a song link plays here instead of opening a new tab.
 * The video is shown small in the bar (YouTube's terms want the player visible, not hidden).
 * Nothing is extracted or proxied: YouTube itself serves the audio, as it does on youtube.com.
 */
(() => {
  const API_SRC = 'https://www.youtube.com/iframe_api';
  let apiPromise = null;
  /** The player once it is ready; while it is being made, the promise of it, so a second tap doesn't make another. */
  let player = null;
  let making = null;
  let queue = [];
  let index = 0;

  const bar = document.createElement('div');
  bar.id = 'utako-player';
  bar.hidden = true;
  bar.innerHTML = `
    <div id="ut-video"></div>
    <div class="ut-text"><strong id="ut-title"></strong><span id="ut-artist"></span></div>
    <div class="ut-buttons">
      <button id="ut-prev" type="button" title="Lagu sebelumnya" aria-label="Lagu sebelumnya">⏮</button>
      <button id="ut-play" type="button" title="Putar atau jeda" aria-label="Putar atau jeda">▶</button>
      <button id="ut-next" type="button" title="Lagu berikutnya" aria-label="Lagu berikutnya">⏭</button>
    </div>`;
  const mount = () => { if (!bar.isConnected) document.body.appendChild(bar); };
  document.addEventListener('DOMContentLoaded', mount);
  if (document.readyState !== 'loading') mount();

  function loadApi() {
    if (apiPromise) return apiPromise;
    apiPromise = new Promise((resolve, reject) => {
      if (window.YT && window.YT.Player) return resolve(window.YT);
      const script = document.createElement('script');
      script.src = API_SRC;
      script.onerror = () => reject(new Error('YouTube player tidak bisa dimuat'));
      window.onYouTubeIframeAPIReady = () => resolve(window.YT);
      document.head.appendChild(script);
      setTimeout(() => { if (!window.YT?.Player) reject(new Error('YouTube player tidak merespons')); }, 12_000);
    });
    return apiPromise;
  }

  function label() {
    const s = queue[index];
    bar.querySelector('#ut-title').textContent = s?.title || 'Lagu Utako';
    bar.querySelector('#ut-artist').textContent = s?.artist || 'YouTube';
    bar.querySelector('#ut-prev').disabled = index <= 0;
    bar.querySelector('#ut-next').disabled = index >= queue.length - 1;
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
              if (e.data === YT.PlayerState.ENDED) next();
              bar.querySelector('#ut-play').textContent = e.data === YT.PlayerState.PLAYING ? '⏸' : '▶';
            },
            onError: () => {
              const notice = document.querySelector('#notice');
              if (notice) notice.textContent = 'Lagu ini tidak bisa diputar di sini. Buka di YouTube.';
              bar.querySelector('#ut-play').textContent = '▶';
              // a removed or blocked video: move on instead of stopping the whole list
              if (queue.length > 1) setTimeout(next, 800);
            },
          },
        });
        setTimeout(() => { if (!settled) { el.remove(); reject(new Error('YouTube player tidak merespons')); } }, 12_000);
      });
      player = made;
      return made;
    })().finally(() => { making = null; });
    return making;
  }

  async function start(at) {
    if (!queue.length) return;
    index = Math.max(0, Math.min(at, queue.length - 1));
    bar.hidden = false;
    document.body.classList.add('has-player');
    label();
    const song = queue[index];
    try {
      const fresh = !player;
      const p = await ensurePlayer(song.id);
      // a player just made already has the id; only a reused one is moved on
      if (!fresh && p.loadVideoById) p.loadVideoById(song.id);
      bar.querySelector('#ut-play').textContent = '▶';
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

  /** Plays one song; [song] is {id, title, artist}. */
  window.UtakoPlay = (song) => { queue = [song]; start(0); };
  /** Plays a list from [at], in order; [songs] are {id, title, artist}. */
  window.UtakoPlayList = (songs, at = 0) => { queue = songs; start(at); };
})();
