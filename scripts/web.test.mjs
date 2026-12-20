import { readFile } from 'node:fs/promises';
import assert from 'node:assert';
import { createContext, runInContext } from 'node:vm';
import { webcrypto } from 'node:crypto';

const root = new URL('../web/', import.meta.url);
const html = await readFile(new URL('index.html', root), 'utf8');
const lib = await readFile(new URL('library.html', root), 'utf8');
const music = await readFile(new URL('music.html', root), 'utf8');
const account = await readFile(new URL('account.html', root), 'utf8');
const js = await readFile(new URL('library.js', root), 'utf8');
const player = await readFile(new URL('player.js', root), 'utf8');
const i18n = await readFile(new URL('i18n.js', root), 'utf8');
const vercel = JSON.parse(await readFile(new URL('vercel.json', root), 'utf8'));

// cleanUrls serves library.html at /library; rewrite targets must use canonical URLs, not .html files.
const rewrites = vercel.rewrites ?? [];
const redirects = vercel.redirects ?? [];
assert.equal(vercel.cleanUrls, true);
assert.ok(!rewrites.some((r) => /\.html$/.test(r.destination)), 'cleanUrls rewrite targets omit .html');
// trailingSlash keeps the slash on incoming paths, so every rewrite source must include it or it never matches.
assert.ok(rewrites.every((r) => r.source === '/' || r.source.endsWith('/')), 'rewrite sources match the trailing-slash URL');
const homeRedirect = redirects.find((r) => r.source === '/');
assert.equal(homeRedirect?.destination, '/id/library/', 'root opens the Indonesian library');
const songRoute = rewrites.find((r) => r.source === '/:id([A-Za-z0-9_-]{11})/');
assert.equal(songRoute?.destination, '/', 'song route targets canonical index');
const songPath = new RegExp(`^/${songRoute.source.slice(5, -2)}/$`);
assert.ok(songPath.test('/Bl0Gtp5FMd4/'), 'reported share link resolves after trailing-slash normalization');
assert.ok(songPath.test('/dQ7xk2LmPa0/'));
for (const path of ['/library/', '/config.js/', '/player.js/', '/short/', '/Bl0Gtp5FMd4/extra/']) {
  assert.ok(!songPath.test(path), `${path} must not rewrite to song page`);
}
// config.js must still be served as a file, so no catch-all rewrite may swallow it
assert.ok(!rewrites.some((r) => r.source === '/(.*)' || r.source === '/*'), 'no catch-all rewrite');
// the song page takes an 11-character id and no secret key
assert.match(html, /\[A-Za-z0-9_-\]\{11\}/);
assert.match(html, /c21\.utako\.biz\.id|utako:\/\/song\//);
assert.doesNotMatch(html + lib + js, /service_role/);
// the account page keeps the session in sessionStorage only, never localStorage
assert.match(js, /sessionStorage\.setItem/);
assert.doesNotMatch(js, /localStorage/);
// it reads the tables the phone syncs
assert.match(js, /rest\/v1|playlists\?select=/);
assert.match(lib, /id="playlists"/);
assert.match(html, /id="title"/);
assert.match(html, /class="music-shell song-shell"/);
assert.match(html, /\/app\.css/);
assert.doesNotMatch(html, /background:\s*#101114/);
assert.doesNotMatch(html, /id="youtube"|Buka YouTube/);
assert.doesNotMatch(html + lib, /Utako 1\.6\.4\. Musik/);
assert.match(html, /\/i18n\.js/);
assert.match(html, /\/icons\.js/);
assert.match(html, /youtube\.com\/oembed/, 'the shared song page reads the real video title from YouTube');
for (const page of [lib, music, account]) {
  assert.match(page, /id="search"/, 'search lives in the page, not an external YouTube redirect');
  assert.match(page, /id="search-results"/, 'search results render on the page');
  assert.match(page, /id="search-clear"/);
}
for (const page of [html, lib, music, account]) {
  assert.match(page, /\/icon\.png/, 'the Utako app icon is the favicon and brand mark');
  assert.match(page, /class="brand-word"/, 'wordmark uses the bold Utako. logo type');
  assert.match(page, /\/icons\.js/);
  assert.doesNotMatch(page, /brand-mark[^>]*>U</, 'no letter tile instead of the real icon');
}
assert.match(lib, /id="language"/);
assert.equal(vercel.trailingSlash, true);
const localeRedirect = redirects.find(r => r.source === '/:lang(id|en|ja)/');
assert.equal(localeRedirect?.destination, '/:lang/library/', 'locale roots open the library');
const localeRoute = rewrites.find(r => r.source === '/:lang(id|en|ja)/library/');
assert.equal(localeRoute?.destination, '/library');
const localeMusic = rewrites.find(r => r.source === '/:lang(id|en|ja)/music/');
assert.equal(localeMusic?.destination, '/music', 'localized music library page');
const localeAccount = rewrites.find(r => r.source === '/:lang(id|en|ja)/account/');
assert.equal(localeAccount?.destination, '/account', 'localized account page');
const playlist = await readFile(new URL('playlist.html', root), 'utf8');
const playlistRoute = rewrites.find(r => r.source === '/playlist/');
assert.equal(playlistRoute?.destination, '/playlist', 'shared playlist page');
const localePlaylist = rewrites.find(r => r.source === '/:lang(id|en|ja)/playlist/');
assert.equal(localePlaylist?.destination, '/playlist', 'localized shared playlist page');
assert.match(playlist, /id="playlist-title"/);
assert.match(playlist, /id="tracks"/);
assert.match(playlist, /UtakoPlayList/);
assert.match(playlist, /utako:\/\/playlist\//);
assert.match(playlist, /URLSearchParams/);
assert.doesNotMatch(playlist, /service_role/);
const localeSong = rewrites.find(r => r.source === '/:lang(id|en|ja)/:id([A-Za-z0-9_-]{11})/');
assert.equal(localeSong?.destination, '/');
assert.equal(localeSong.source, '/:lang(id|en|ja)/:id([A-Za-z0-9_-]{11})/');
const localeSongPath = /^\/(?:id|en|ja)\/[A-Za-z0-9_-]{11}\/$/;
for (const lang of ['id', 'en', 'ja']) assert.ok(localeSongPath.test(`/${lang}/FMs5j-EWd58/`));
assert.ok(!localeSongPath.test('/fr/FMs5j-EWd58/'));
assert.ok(!localeSongPath.test('/en/invalid/'));
// every top-level nav link points at a real page with its own job
for (const page of [lib, music, account]) {
  assert.match(page, /class="main-nav"/);
  assert.match(page, /href="\/music"[^>]*>Library</);
  assert.match(page, /href="\/account"[^>]*>Akun</);
  assert.match(page, /id="language"/);
}
assert.match(music, /data-page="music"/);
assert.match(account, /data-page="account"/);
assert.match(music, /id="library-stats"/, 'music page shows library stats');
assert.match(music, /id="all-songs"/, 'music page lists every song');
assert.match(account, /id="accountEmail"/, 'account page shows the signed-in email');
assert.match(account, /id="googleSignIn"/, 'account page owns sign-in');
assert.doesNotMatch(music, /id="googleSignIn"/, 'music page does not duplicate sign-in');

function languagePage(path) {
  const context = createContext({ location: new URL(path, 'https://c21.utako.biz.id'), URL, window: {}, document: { documentElement: {}, addEventListener() {} } });
  runInContext(i18n, context);
  return context.window.UtakoI18n;
}
for (const [lang, label, count] of [['id', 'Buka Utako', '1 lagu'], ['en', 'Open Utako', '1 song'], ['ja', 'Utakoで開く', '1曲']]) {
  const page = languagePage(`/${lang}/FMs5j-EWd58/`);
  assert.equal(page.lang, lang);
  assert.equal(page.route[0], 'FMs5j-EWd58');
  assert.equal(page.t('Buka Utako'), label);
  assert.equal(page.songCount(1), count);
  assert.equal(page.playlistCount(2), lang === 'id' ? '2 playlist' : lang === 'en' ? '2 playlists' : '2プレイリスト');
  assert.equal(page.href('/library#auth'), `/${lang}/library/#auth`);
  assert.equal(page.href('/music#recommend-heading'), `/${lang}/music/#recommend-heading`);
  assert.equal(page.href('/account'), `/${lang}/account/`);
  assert.equal(page.href('/FMs5j-EWd58'), `/${lang}/FMs5j-EWd58/`);
  assert.equal(page.href('https://example.com'), 'https://example.com');
}
assert.equal(languagePage('/FMs5j-EWd58').lang, 'id');
assert.equal(languagePage('/ja/library/').route[0], 'library');
assert.equal(languagePage('/id/').home, '/id/library/');
// the song page plays here: the player is loaded, and the bar's button calls it
assert.match(html, /\/player\.js/);
assert.match(html, /id="play"/);
assert.match(js, /UtakoPlay|UtakoPlayList/);
assert.match(lib, /\/player\.js/);
assert.match(lib, /\/icons\.js/);
const icons = await readFile(new URL('icons.js', root), 'utf8');
const appCss = await readFile(new URL('app.css', root), 'utf8');
assert.match(icons, /window\.UtakoIcons/, 'one shared icon set');
for (const name of ['search', 'play', 'pause', 'prev', 'next', 'music', 'history', 'refresh', 'logout', 'download', 'external', 'user', 'library']) {
  assert.match(icons, new RegExp(`\\b${name}:`), `icon ${name} exists`);
}
assert.match(appCss, /\.brand-word\s*\{[^}]*font-family:\s*"Manrope"/, 'wordmark uses the bold Utako. typeface');
assert.match(appCss, /\.brand-word i\s*\{[^}]*color:\s*var\(--accent\)/, 'the dot in Utako. is Ember orange');
assert.match(player, /data-icon="prev"/);
assert.match(player, /data-icon="play"/);
assert.match(player, /data-icon="next"/);
assert.match(player, /window\.UtakoIcons\?\.get/);
assert.doesNotMatch(lib + music + account + html, /[♫▶⏮⏭⏸⌕↗]/, 'no emoji glyphs as icons in the pages');
// the player uses YouTube's own embed, and never a proxy or a key
assert.match(player, /youtube\.com\/iframe_api/);
assert.match(player, /UtakoPlayList/);
assert.doesNotMatch(player, /service_role|api_key=|proxy/);
// the bar shows a round spinning cover, centred transport controls and a progress bar above them
const playerCss = await readFile(new URL('player.css', root), 'utf8');
assert.match(lib, /id="ytm-recommendations"/);
assert.doesNotMatch(lib, /夜に駆ける|うっせぇわ|PILIHAN EDITORIAL/, 'no hard-coded recommendation cards');
assert.match(player, /id="ut-thumb"/);
assert.match(player, /id="ut-seek"/);
assert.match(player, /i\.ytimg\.com\/vi\//);
assert.match(player, /seekTo/);
assert.match(playerCss, /\.ut-thumb\s*\{[^}]*border-radius:\s*50%/);
assert.match(playerCss, /\.playing\s+\.ut-thumb\s*\{[^}]*animation:\s*ut-spin/);
assert.match(playerCss, /\.ut-buttons\s*\{[^}]*justify-content:\s*center/);
assert.match(playerCss, /\.ut-progress\s*\{/);
assert.match(playerCss, /\.ut-bar\s*\{[^}]*grid-template-columns:\s*minmax\(0,\s*1fr\)\s+auto\s+minmax\(0,\s*1fr\)/);
assert.match(playerCss, /#ut-video\s*\{[^}]*opacity:\s*0/, 'the floating YouTube video box stays hidden');
assert.doesNotMatch(playerCss, /#ut-video:not\(:empty\)/, 'no visible floating video frame');
const ytmusic = await import('../web/api/ytmusic.js');
const sample = {
  contents: {
    singleColumnBrowseResultsRenderer: {
      tabs: [{
        tabRenderer: {
          content: {
            sectionListRenderer: {
              contents: [{
                musicCarouselShelfRenderer: {
                  contents: [{
                    musicResponsiveListItemRenderer: {
                      playlistItemData: { videoId: 'BLQPNaBklGA' },
                      flexColumns: [
                        { musicResponsiveListItemFlexColumnRenderer: { text: { runs: [{ text: 'Negoro Angin' }] } } },
                        { musicResponsiveListItemFlexColumnRenderer: { text: { runs: [{ text: 'Denny Caknan' }, { text: ' • ' }, { text: '174 jt pemutaran' }] } } },
                      ],
                      thumbnail: { musicThumbnailRenderer: { thumbnail: { thumbnails: [{ url: 'https://yt3.googleusercontent.com/a=w60-h60' }] } } },
                    },
                  }],
                },
              }],
            },
          },
        },
      }],
    },
  },
};
const parsed = ytmusic.parseSongs(sample);
assert.deepEqual(parsed, [{ id: 'BLQPNaBklGA', title: 'Negoro Angin', artist: 'Denny Caknan', thumb: 'https://yt3.googleusercontent.com/a=w60-h60' }]);
const apiSource = await readFile(new URL('api/ytmusic.js', root), 'utf8');
assert.match(apiSource, /youtubei\/v1\/search/, 'search uses YouTube Music search');
assert.match(apiSource, /EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D/, 'search asks for songs only');
assert.match(apiSource, /url\.searchParams\.get\('q'\)/, 'the API accepts a search query');
const download = await import('../web/api/download.js');
assert.equal(rewrites.find(r => r.source === '/v1/update/download/')?.destination, '/api/download', 'update download route');
const sampleReleases = [
  { draft: true, assets: [{ name: 'Utako-9.9.9-android.apk', browser_download_url: 'https://example/draft.apk' }] },
  { prerelease: true, assets: [{ name: 'Utako-9.9.8-android.apk', browser_download_url: 'https://example/pre.apk' }] },
  { assets: [
    { name: 'Utako-1.6.4-windows-x64.msi', browser_download_url: 'https://example/win.msi' },
    { name: 'Utako-1.6.4-android.apk', browser_download_url: 'https://example/android.apk' },
  ] },
];
assert.equal(download.pickAsset(sampleReleases, 'android'), 'https://example/android.apk');
assert.equal(download.pickAsset(sampleReleases, 'windows'), 'https://example/win.msi');
assert.equal(download.pickAsset(sampleReleases, 'linux'), null);
// Google is the only sign-in option; callbacks use a one-time PKCE verifier.
assert.match(lib, /id="googleSignIn"/);
assert.doesNotMatch(lib, /authForm|id="(?:email|password|switch)"/);
assert.doesNotMatch(js, /grant_type=password|authCall\('signup'/);

async function accountPage({ href = 'https://music.example/library', pending, blocked = false, tokenStatus = 200 } = {}) {
  const values = new Map(pending === undefined ? [] : [['utako.oauth', pending]]);
  const nodes = new Map();
  const requests = [];
  const location = new URL(href);
  let assigned;
  location.assign = (url) => { assigned = url; };
  const context = createContext({
    URL, URLSearchParams, TextEncoder, Uint8Array, CustomEvent, crypto: webcrypto, btoa,
    window: { UTAKO_SUPABASE: { url: 'https://auth.example', key: 'public-key' }, addEventListener() {} },
    document: {
      documentElement: {},
      querySelector(selector) {
        if (!nodes.has(selector)) nodes.set(selector, { addEventListener(type, listener) { this[type] = listener; } });
        return nodes.get(selector);
      },
      addEventListener() {},
      dispatchEvent() {},
    },
    location,
    history: { replaceState(_state, _title, path) { location.href = new URL(path, location).href; } },
    sessionStorage: {
      getItem(key) { if (blocked) throw new Error('Storage blocked'); return values.get(key) ?? null; },
      setItem(key, value) { if (blocked) throw new Error('Storage blocked'); values.set(key, value); },
      removeItem(key) { if (blocked) throw new Error('Storage blocked'); values.delete(key); },
    },
    async fetch(url, options) {
      requests.push({ url, ...options });
      if (url.includes('/auth/v1/token')) return {
        ok: tokenStatus === 200,
        status: tokenStatus,
        text: async () => JSON.stringify(tokenStatus === 200
          ? { access_token: 'access', refresh_token: 'refresh', expires_in: 3600, user: { id: 'user', email: 'test@example.com' } }
          : { msg: 'Kode ditolak' }),
      };
      return { ok: true, json: async () => [] };
    },
  });
  runInContext(i18n, context);
  await runInContext(`(async () => { ${js}\n })()`, context);
  return { values, nodes, requests, location, get assigned() { return assigned; } };
}

const start = await accountPage();
await start.nodes.get('#googleSignIn').click();
const authorize = new URL(start.assigned);
assert.equal(authorize.origin, 'https://auth.example');
assert.equal(authorize.searchParams.get('provider'), 'google');
assert.equal(authorize.searchParams.get('code_challenge_method'), 's256');
const pending = start.values.get('utako.oauth');
const attempt = JSON.parse(pending);
const challenge = Buffer.from(await webcrypto.subtle.digest('SHA-256', new TextEncoder().encode(attempt.verifier))).toString('base64url');
assert.equal(authorize.searchParams.get('code_challenge'), challenge);
const redirect = new URL(authorize.searchParams.get('redirect_to'));
assert.equal(redirect.pathname, '/library');
assert.equal(redirect.searchParams.get('oauth_state'), attempt.state);
for (const lang of ['id', 'en', 'ja']) {
  const localized = await accountPage({ href: `https://music.example/${lang}/` });
  await localized.nodes.get('#googleSignIn').click();
  const destination = new URL(new URL(localized.assigned).searchParams.get('redirect_to'));
  assert.equal(destination.pathname, `/${lang}/`, 'Google callback must keep its language path');
}
redirect.searchParams.set('code', 'auth-code');
const signedIn = await accountPage({ href: redirect.href, pending });
assert.equal(signedIn.location.search, '');
assert.equal(signedIn.values.has('utako.oauth'), false);
assert.equal(JSON.parse(signedIn.values.get('utako.session')).access_token, 'access');
assert.deepEqual(JSON.parse(signedIn.requests[0].body), { auth_code: 'auth-code', code_verifier: attempt.verifier });
assert.match(signedIn.requests[0].url, /grant_type=pkce$/);
await signedIn.nodes.get('#signOut').click();
assert.equal(signedIn.values.has('utako.session'), false);
assert.equal(signedIn.nodes.get('#library').hidden, true);
assert.equal(signedIn.nodes.get('#auth').hidden, false);

for (const invalid of [undefined, '{bad json', JSON.stringify({ ...attempt, state: 'wrong' }),
  JSON.stringify({ ...attempt, startedAt: Date.now() - 700_000 })]) {
  const page = await accountPage({ href: redirect.href, pending: invalid });
  assert.equal(page.requests.length, 0, 'invalid callbacks never exchange tokens');
  assert.equal(page.values.has('utako.session'), false);
  assert.equal(page.values.has('utako.oauth'), false);
  assert.equal(page.location.search, '');
  assert.ok(page.nodes.get('#status').textContent);
}
const denied = new URL(redirect);
denied.searchParams.delete('code');
denied.hash = 'error=access_denied&error_description=Cancelled';
const cancelled = await accountPage({ href: denied.href, pending });
assert.equal(cancelled.nodes.get('#status').textContent, 'Cancelled');
assert.equal(cancelled.location.hash, '');
assert.equal(cancelled.requests.length, 0);
const implicit = await accountPage({ href: 'https://music.example/library#access_token=untrusted' });
assert.equal(implicit.location.hash, '');
assert.equal(implicit.requests.length, 0);
assert.equal(implicit.values.has('utako.session'), false);
const refused = await accountPage({ href: redirect.href, pending, tokenStatus: 400 });
assert.equal(refused.nodes.get('#status').textContent, 'Kode ditolak');
assert.equal(refused.values.has('utako.session'), false);
const blocked = await accountPage({ blocked: true });
await blocked.nodes.get('#googleSignIn').click();
assert.equal(blocked.assigned, undefined);
assert.equal(blocked.nodes.get('#googleSignIn').disabled, false);
assert.equal(blocked.nodes.get('#status').textContent, 'Storage blocked');
console.log('web ok (id/en/ja routes, translations, Google PKCE, callback validation, cancellation, storage failure)');
