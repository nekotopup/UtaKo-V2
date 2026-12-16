// YouTube Music home recommendations and search, proxied because the browser cannot call YouTube's inner API directly.
const HOME = 'https://music.youtube.com/';
const BROWSE = 'https://music.youtube.com/youtubei/v1/browse?prettyPrint=false';
const SEARCH = 'https://music.youtube.com/youtubei/v1/search?prettyPrint=false';
const SONG_FILTER = 'EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D';
const CLIENT_NAME = 'WEB_REMIX';
const CLIENT_NAME_HEADER = '67';
const FALLBACK_VERSION = '1.20261213.16.00';
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36';
const VIDEO = /^[A-Za-z0-9_-]{11}$/;
let versionCache = { value: null, at: 0 };

async function clientVersion() {
  if (versionCache.value && Date.now() - versionCache.at < 6 * 60 * 60 * 1000) return versionCache.value;
  try {
    const response = await fetch(HOME, {
      headers: { 'User-Agent': UA, 'Accept-Language': 'id-ID,id;q=0.9,en;q=0.8' },
    });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const html = await response.text();
    const version = /"INNERTUBE_CLIENT_VERSION"\s*:\s*"([0-9.]+)"/.exec(html)?.[1];
    if (version) {
      versionCache = { value: version, at: Date.now() };
      return version;
    }
  } catch {
    // Fall through to the last known client version.
  }
  return versionCache.value || FALLBACK_VERSION;
}

function text(node) {
  if (!node || typeof node !== 'object') return '';
  if (typeof node.simpleText === 'string') return node.simpleText;
  if (!Array.isArray(node.runs)) return '';
  return node.runs.map((run) => (typeof run?.text === 'string' ? run.text : '')).join('');
}

function parseSongs(root) {
  const songs = [];
  const seen = new Set();
  function walk(node) {
    if (!node || typeof node !== 'object') return;
    if (Array.isArray(node)) {
      for (const value of node) walk(value);
      return;
    }
    const row = node.musicResponsiveListItemRenderer;
    if (row) {
      const columns = Array.isArray(row.flexColumns) ? row.flexColumns : [];
      const title = text(columns[0]?.musicResponsiveListItemFlexColumnRenderer?.text).trim();
      const artist = text(columns[1]?.musicResponsiveListItemFlexColumnRenderer?.text).split(' • ')[0].trim();
      const id = row.playlistItemData?.videoId
        || row.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint?.videoId
        || row.navigationEndpoint?.watchEndpoint?.videoId;
      const thumbs = row.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails;
      const thumb = Array.isArray(thumbs) && thumbs.length ? thumbs[thumbs.length - 1]?.url : '';
      if (VIDEO.test(id || '') && title && !seen.has(id)) {
        seen.add(id);
        songs.push({ id, title, artist: artist || 'YouTube Music', thumb: typeof thumb === 'string' ? thumb : '' });
      }
    }
    for (const value of Object.values(node)) {
      if (value && typeof value === 'object') walk(value);
    }
  }
  walk(root);
  return songs.slice(0, 12);
}

function send(res, code, body) {
  if (typeof res.status === 'function' && typeof res.json === 'function') return res.status(code).json(body);
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(body));
}

function headers(hl, version) {
  return {
    'Content-Type': 'application/json',
    'User-Agent': UA,
    'Accept-Language': hl === 'ja' ? 'ja-JP,ja;q=0.9' : hl === 'en' ? 'en-US,en;q=0.9' : 'id-ID,id;q=0.9',
    'X-YouTube-Client-Name': CLIENT_NAME_HEADER,
    'X-YouTube-Client-Version': version,
    'Origin': 'https://music.youtube.com',
  };
}

async function browse(hl, version) {
  const response = await fetch(BROWSE, {
    method: 'POST',
    headers: headers(hl, version),
    body: JSON.stringify({
      context: { client: { clientName: CLIENT_NAME, clientVersion: version, hl, gl: 'ID' } },
      browseId: 'FEmusic_home',
    }),
    signal: AbortSignal.timeout(9000),
  });
  if (!response.ok) throw new Error(`YouTube Music HTTP ${response.status}`);
  return parseSongs(await response.json());
}

async function search(query, hl, version) {
  const response = await fetch(SEARCH, {
    method: 'POST',
    headers: headers(hl, version),
    body: JSON.stringify({
      context: { client: { clientName: CLIENT_NAME, clientVersion: version, hl, gl: 'ID' } },
      query,
      params: SONG_FILTER,
    }),
    signal: AbortSignal.timeout(9000),
  });
  if (!response.ok) throw new Error(`YouTube Music HTTP ${response.status}`);
  return parseSongs(await response.json());
}

async function handler(req, res) {
  try {
    const url = new URL(req.url || '/', 'http://localhost');
    const requested = url.searchParams.get('hl');
    const hl = ['id', 'en', 'ja'].includes(requested) ? requested : 'id';
    const version = await clientVersion();
    const query = (url.searchParams.get('q') || '').trim().slice(0, 120);
    // YouTube Music sometimes returns an empty home for one locale on a cold edge; retry, then fall back to English.
    let songs = [];
    for (const locale of [hl, hl, 'en']) {
      try {
        songs = query ? await search(query, locale, version) : await browse(locale, version);
        if (songs.length) break;
      } catch { /* try the next attempt */ }
    }
    if (!songs.length) throw new Error(query ? 'No search results' : 'No recommendations');
    res.setHeader('Cache-Control', 'public, s-maxage=1800, stale-while-revalidate=3600');
    send(res, 200, { songs });
  } catch {
    res.setHeader('Cache-Control', 'no-store');
    send(res, 502, { songs: [] });
  }
}

module.exports = handler;
module.exports.parseSongs = parseSongs;
