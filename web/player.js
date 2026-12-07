/*
 * The web player: YouTube's embedded IFrame player, so a song link plays here instead of opening a new tab.
 * The video is shown small in the bar (YouTube's terms want the player visible, not hidden).
 * Nothing is extracted or proxied: YouTube itself serves the audio, as it does on youtube.com.
 */
(() => {
  const API_SRC = 'https://www.youtube.com/iframe_api';
  let apiPromise = null;
  let player = null;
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
    document.querySelector('#ut-title').textContent = s?.title || 'Lagu Utako';
    document.querySelector('#ut-artist').textContent = s?.artist || 'YouTube';
    document.querySelector('#ut-prev').disabled = index <= 0;
    document.querySelector('#ut-next').disabled = index >= queue.length - 1;
  }

  async function ensurePlayer(videoId) {
    const YT = await loadApi();
    if (player) return player;
    player = await new Promise((resolve, reject) => {
      const host = document.querySelector('#ut-video');
      const el = document.createElement('div');
      host.appendChild(el);
      const made = new YT.Player(el, {
        width: '100%',
        height: '100%',
        videoId,
        playerVars: { autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1 },
        events: {
          onReady: () => resolve(made),
          onStateChange: (e) => {
            if (e.data === YT.PlayerState.ENDED) next();
            document.querySelector('#ut-play').textContent = e.data === YT.PlayerState.PLAYING ? '⏸' : '▶';
          },
          onError: () => {
            const notice = document.querySelector('#notice');
            if (notice) notice.textContent = 'Lagu ini tidak bisa diputar di sini. Buka di YouTube.';
            document.querySelector('#ut-play').textContent = '▶';
            // a removed or blocked video: move on instead of stopping the whole list
            if (queue.length > 1) setTimeout(next, 800);
          },
        },
      });
      setTimeout(() => reject(new Error('YouTube player tidak merespons')), 12_000);
    });
    return player;
  }

  async function start(at) {
    if (!queue.length) return;
    index = Math.max(0, Math.min(at, queue.length - 1));
    bar.hidden = false;
    document.body.classList.add('has-player');
    label();
    try {
      const p = await ensurePlayer(queue[index].id);
      if (p.loadVideoById) p.loadVideoById(queue[index].id);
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

  document.querySelector('#ut-play').addEventListener('click', toggle);
  document.querySelector('#ut-next').addEventListener('click', next);
  document.querySelector('#ut-prev').addEventListener('click', prev);

  /** Plays one song; [song] is {id, title, artist}. */
  window.UtakoPlay = (song) => { queue = [song]; start(0); };
  /** Plays a list from [at], in order; [songs] are {id, title, artist}. */
  window.UtakoPlayList = (songs, at = 0) => { queue = songs; start(at); };
})();
