// Latest UtaKo installer for an OS, redirected from GitHub's public downloads releases.
// /v1/update/download?pkg=com.utako.app&os=android -> /api/download (vercel.json rewrite).
const RELEASES = 'https://api.github.com/repos/nekotopup/utako-downloads/releases?per_page=30';
const EXT = { android: '.apk', windows: '.msi', macos: '.dmg', linux: '.AppImage', ios: '.ipa' };

function pickAsset(releases, os) {
  const ext = EXT[os];
  if (!ext) return null;
  for (const release of releases) {
    if (release.draft || release.prerelease) continue;
    const asset = (release.assets || []).find((a) => typeof a?.name === 'string' && a.name.endsWith(ext));
    if (asset?.browser_download_url) return asset.browser_download_url;
  }
  return null;
}

async function handler(req, res) {
  const url = new URL(req.url || '/', 'http://localhost');
  const pkg = url.searchParams.get('pkg');
  const os = (url.searchParams.get('os') || '').toLowerCase();
  if (pkg !== 'com.utako.app') return send(res, 404, { error: 'unknown package' });
  if (!EXT[os]) return send(res, 400, { error: 'unsupported os' });
  try {
    const response = await fetch(RELEASES, {
      headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'Utako-Updater' },
      signal: AbortSignal.timeout(9000),
    });
    if (!response.ok) throw new Error(`GitHub HTTP ${response.status}`);
    const target = pickAsset(await response.json(), os);
    if (!target) return send(res, 404, { error: 'no release' });
    res.setHeader('Cache-Control', 'public, s-maxage=300, stale-while-revalidate=600');
    res.statusCode = 302;
    res.setHeader('Location', target);
    res.end();
  } catch {
    send(res, 502, { error: 'upstream failed' });
  }
}

function send(res, status, body) {
  res.statusCode = status;
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('Content-Type', 'application/json');
  res.end(JSON.stringify(body));
}

module.exports = handler;
module.exports.pickAsset = pickAsset;
