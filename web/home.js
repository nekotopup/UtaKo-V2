// Browser-local listening, not invented recommendations or a copy of the Google session.
(() => {
  const key = 'utako.recents';
  const lang = window.UtakoI18n?.lang || 'id';
  const songCount = window.UtakoI18n?.songCount || (count => `${count} lagu`);
  const valid = song => song && /^[A-Za-z0-9_-]{11}$/.test(song.id) && typeof song.title === 'string' && typeof song.artist === 'string';
  let recent = [];
  try {
    const saved = JSON.parse(localStorage.getItem(key) || '[]');
    if (Array.isArray(saved)) recent = saved.filter(valid).slice(0, 12);
  } catch { /* Storage can be disabled; playback remains available. */ }
  const recents = document.querySelector('#local-recents');
  function renderRecent() {
    if (!recent.length) return;
    recents.replaceChildren(...recent.map(song => {
      const button = document.createElement('button');
      button.type = 'button'; button.className = 'music-card song';
      Object.assign(button.dataset, song);
      const art = document.createElement('span'); art.className = 'card-art';
      const image = document.createElement('img'); image.alt = ''; image.loading = 'lazy'; image.src = `https://i.ytimg.com/vi/${song.id}/hqdefault.jpg`;
      art.append(image);
      const title = document.createElement('strong'); title.textContent = song.title;
      const artist = document.createElement('small'); artist.textContent = song.artist;
      title.dataset.noI18n = ''; artist.dataset.noI18n = '';
      button.append(art, title, artist); return button;
    }));
  }
  renderRecent();
  document.addEventListener('utako:play', event => {
    const song = event.detail;
    if (!valid(song)) return;
    recent = [{ id: song.id, title: song.title, artist: song.artist }, ...recent.filter(old => old.id !== song.id)].slice(0, 12);
    try { localStorage.setItem(key, JSON.stringify(recent)); } catch { /* No persistent storage in some private windows. */ }
    renderRecent();
  });
  document.addEventListener('utako:library', event => {
    const sidebar = document.querySelector('#sidebar-playlists'); sidebar.replaceChildren();
    for (const playlist of event.detail) {
      const button = document.createElement('button'); button.type = 'button'; button.className = 'rail-item';
      button.dataset.playList = playlist.id;
      const art = document.createElement('span'); art.className = 'art mix-art'; art.textContent = '♫';
      const text = document.createElement('span');
      const title = document.createElement('strong'); title.textContent = playlist.name;
      title.dataset.noI18n = '';
      const count = document.createElement('small'); count.textContent = songCount((window.utakoSongs?.[playlist.id] || []).length);
      text.append(title, count); button.append(art, text); sidebar.append(button);
    }
  });
  document.querySelector('#search').addEventListener('input', event => {
    const query = event.target.value.trim().toLocaleLowerCase(lang);
    document.querySelectorAll('.music-card.song, .playlist, #sidebar-playlists .rail-item').forEach(card => {
      card.hidden = !!query && !card.textContent.toLocaleLowerCase(lang).includes(query);
    });
  });
  document.querySelector('#search-form').addEventListener('submit', event => {
    if (!document.querySelector('#search').value.trim()) event.preventDefault();
  });
})();
