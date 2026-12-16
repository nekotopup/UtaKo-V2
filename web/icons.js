// One small stroke icon set for every page and for the player bar built in JS.
// Icons inherit currentColor so the brown/ember theme and the dark player stay in charge.
(() => {
  const wrap = (body) => `<svg class="ic" viewBox="0 0 24 24" aria-hidden="true" focusable="false" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${body}</svg>`;
  const icons = {
    search: wrap('<circle cx="11" cy="11" r="6.5"/><path d="m20 20-3.8-3.8"/>'),
    arrowRight: wrap('<path d="M4.5 12h15M13.5 6l6 6-6 6"/>'),
    arrowUpRight: wrap('<path d="M7 17 17 7"/><path d="M8.5 7H17v8.5"/>'),
    external: wrap('<path d="M13.5 5H19v5.5"/><path d="M19 5l-8 8"/><path d="M19 14.5V19H5V5h4.5"/>'),
    play: wrap('<path d="M8 5.2v13.6L19 12z" fill="currentColor"/>'),
    pause: wrap('<path d="M8.5 5.5v13M15.5 5.5v13" stroke-width="2.6"/>'),
    prev: wrap('<path d="M6.5 5.5v13"/><path d="M19 5.5v13L8.5 12z" fill="currentColor"/>'),
    next: wrap('<path d="M17.5 5.5v13"/><path d="M5 5.5v13L15.5 12z" fill="currentColor"/>'),
    music: wrap('<path d="M9 17.5V6.2l10-2v11.3"/><circle cx="6.5" cy="17.5" r="2.5"/><circle cx="16.5" cy="15.5" r="2.5"/>'),
    history: wrap('<path d="M4 12a8 8 0 1 0 2.6-5.9L4 8.5"/><path d="M4 4v4.5h4.5"/><path d="M12 8v4.5l3 1.8"/>'),
    library: wrap('<path d="M4 5v14M9 5v14"/><path d="m13.5 5.8 5.2 13.4"/>'),
    compass: wrap('<circle cx="12" cy="12" r="8.5"/><path d="m15.4 8.6-2 4.8-4.8 2 2-4.8z"/>'),
    refresh: wrap('<path d="M20 12a8 8 0 0 0-13.7-5.6L4 8.6"/><path d="M4 4.5v4.1h4.1"/><path d="M4 12a8 8 0 0 0 13.7 5.6L20 15.4"/><path d="M20 19.5v-4.1h-4.1"/>'),
    logout: wrap('<path d="M10 5.5H5.5v13H10"/><path d="m14 8.5 3.5 3.5L14 15.5"/><path d="M17.5 12H9.5"/>'),
    user: wrap('<circle cx="12" cy="8.5" r="3.8"/><path d="M4.8 19.5c1.4-3.6 4.4-5.3 7.2-5.3s5.8 1.7 7.2 5.3"/>'),
    volume: wrap('<path d="M4.5 10v4h3l4 3.2V6.8l-4 3.2z"/><path d="M15 9.2a4 4 0 0 1 0 5.6"/><path d="M17.5 6.7a7.5 7.5 0 0 1 0 10.6"/>'),
    download: wrap('<path d="M12 4v11"/><path d="m7.5 10.5 4.5 4.5 4.5-4.5"/><path d="M5 19.5h14"/>'),
    close: wrap('<path d="M6.5 6.5l11 11M17.5 6.5l-11 11"/>'),
    spark: wrap('<path d="M12 3.5l1.8 5.2 5.2 1.8-5.2 1.8L12 17.5l-1.8-5.2L5 10.5l5.2-1.8z"/>'),
  };
  window.UtakoIcons = {
    get(name) { return icons[name] || ''; },
    apply(root = document) {
      root.querySelectorAll('[data-icon]').forEach((el) => {
        const name = el.getAttribute('data-icon');
        if (icons[name]) el.innerHTML = icons[name];
      });
    },
  };
  document.addEventListener('DOMContentLoaded', () => window.UtakoIcons.apply());
})();
