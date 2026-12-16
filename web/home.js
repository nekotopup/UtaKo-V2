// Browser-local listening plus live YouTube Music search and recommendations.
(() => {
  const key = 'utako.recents';
  const lang = window.UtakoI18n?.lang || 'id';
  const t = window.UtakoI18n?.t || (text => text);
  const songCount = window.UtakoI18n?.songCount || (count => `${count} lagu`);
  const icon = name => window.UtakoIcons?.get(name) || '';
  const valid = song => song && /^[A-Za-z0-9_-]{11}$/.test(song.id) && typeof song.title === 'string' && typeof song.artist === 'string';
  let recent = [];
  try {
    const saved = JSON.parse(localStorage.getItem(key) || '[]');
    if (Array.isArray(saved)) recent = saved.filter(valid).slice(0, 12);
  } catch { /* Storage can be disabled; playback remains available. */ }
  const recents = document.querySelector('#local-recents');
  const recommendations = document.querySelector('#ytm-recommendations');
  const searchForm = document.querySelector('#search-form');
  const searchInput = document.querySelector('#search');
  const searchSection = document.querySelector('#search-results');
  const searchGrid = document.querySelector('#search-grid');
  const searchHeading = document.querySelector('#search-heading');
  const searchClear = document.querySelector('#search-clear');

  function renderCards(container, songs) {
    container.replaceChildren(...songs.map(song => {
      const button = document.createElement('button');
      button.type = 'button'; button.className = 'music-card song';
      Object.assign(button.dataset, song);
      const art = document.createElement('span'); art.className = 'card-art';
      const image = document.createElement('img'); image.alt = ''; image.loading = 'lazy';
      image.src = song.thumb || `https://i.ytimg.com/vi/${song.id}/hqdefault.jpg`;
      image.addEventListener('error', () => { image.src = `https://i.ytimg.com/vi/${song.id}/hqdefault.jpg`; }, { once: true });
      const play = document.createElement('span'); play.className = 'card-play'; play.setAttribute('aria-hidden', 'true'); play.innerHTML = icon('play');
      art.append(image, play);
      const title = document.createElement('strong'); title.textContent = song.title;
      const artist = document.createElement('small'); artist.textContent = song.artist;
      title.dataset.noI18n = ''; artist.dataset.noI18n = '';
      button.append(art, title, artist); return button;
    }));
  }
  function renderRecent() {
    if (!recents || !recent.length) return;
    renderCards(recents, recent);
  }
  function stateMessage(container, message, retry) {
    const box = document.createElement('p');
    box.className = 'empty-state';
    box.textContent = message;
    if (retry) {
      const button = document.createElement('button');
      button.type = 'button'; button.className = 'secondary';
      button.innerHTML = `${icon('refresh')}${t('Coba lagi')}`;
      button.addEventListener('click', retry);
      box.append(' ', button);
    }
    container.replaceChildren(box);
  }
  async function loadRecommendations() {
    if (!recommendations) return;
    const loading = document.createElement('p');
    loading.className = 'empty-state'; loading.textContent = t('Memuat rekomendasi…');
    recommendations.replaceChildren(loading);
    try {
      const response = await fetch(`/api/ytmusic?hl=${encodeURIComponent(lang)}`, { headers: { Accept: 'application/json' } });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const data = await response.json();
      const songs = (Array.isArray(data.songs) ? data.songs : []).filter(valid).slice(0, 12);
      if (!songs.length) throw new Error('Empty');
      renderCards(recommendations, songs);
    } catch {
      stateMessage(recommendations, t('Rekomendasi YouTube Music belum bisa dimuat.'), loadRecommendations);
    }
  }

  // Live search: results play in the bar on this page instead of leaving for youtube.com.
  let searchSeq = 0;
  let searchTimer = null;
  let lastQuery = '';
  async function runSearch(query) {
    if (!searchSection || !searchGrid) return;
    const clean = query.trim();
    lastQuery = clean;
    if (!clean) {
      searchSeq += 1;
      searchSection.hidden = true;
      searchGrid.replaceChildren();
      return;
    }
    searchSection.hidden = false;
    if (searchHeading) searchHeading.textContent = clean;
    const seq = ++searchSeq;
    stateMessage(searchGrid, t('Mencari di YouTube Music…'));
    try {
      const response = await fetch(`/api/ytmusic?q=${encodeURIComponent(clean)}&hl=${encodeURIComponent(lang)}`, { headers: { Accept: 'application/json' } });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const data = await response.json();
      if (seq !== searchSeq) return;
      const songs = (Array.isArray(data.songs) ? data.songs : []).filter(valid).slice(0, 12);
      if (!songs.length) { stateMessage(searchGrid, t('Lagu tidak ditemukan. Coba kata lain.')); return; }
      renderCards(searchGrid, songs);
    } catch {
      if (seq === searchSeq) stateMessage(searchGrid, t('Pencarian gagal. Coba lagi.'), () => runSearch(lastQuery));
    }
  }
  function scheduleSearch() {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => runSearch(searchInput.value), 320);
  }

  renderRecent();
  loadRecommendations();
  document.addEventListener('utako:play', event => {
    const song = event.detail;
    if (!valid(song)) return;
    recent = [{ id: song.id, title: song.title, artist: song.artist }, ...recent.filter(old => old.id !== song.id)].slice(0, 12);
    try { localStorage.setItem(key, JSON.stringify(recent)); } catch { /* No persistent storage in some private windows. */ }
    renderRecent();
  });
  document.addEventListener('utako:library', event => {
    const sidebar = document.querySelector('#sidebar-playlists');
    if (!sidebar) return;
    sidebar.replaceChildren();
    for (const playlist of event.detail) {
      const button = document.createElement('button'); button.type = 'button'; button.className = 'rail-item';
      button.dataset.playList = playlist.id;
      const art = document.createElement('span'); art.className = 'art mix-art'; art.innerHTML = icon('music');
      const text = document.createElement('span');
      const title = document.createElement('strong'); title.textContent = playlist.name;
      title.dataset.noI18n = '';
      const count = document.createElement('small'); count.textContent = songCount((window.utakoSongs?.[playlist.id] || []).length);
      text.append(title, count); button.append(art, text); sidebar.append(button);
    }
  });
  if (searchInput) searchInput.addEventListener('input', scheduleSearch);
  if (searchForm) searchForm.addEventListener('submit', event => {
    event.preventDefault();
    clearTimeout(searchTimer);
    runSearch(searchInput.value);
  });
  if (searchClear) searchClear.addEventListener('click', () => {
    searchInput.value = '';
    clearTimeout(searchTimer);
    runSearch('');
    searchInput.focus();
  });
})();
