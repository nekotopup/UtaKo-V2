import { readFile } from 'node:fs/promises';
import assert from 'node:assert';

const root = new URL('../web/', import.meta.url);
const html = await readFile(new URL('index.html', root), 'utf8');
const lib = await readFile(new URL('library.html', root), 'utf8');
const js = await readFile(new URL('library.js', root), 'utf8');
const vercel = JSON.parse(await readFile(new URL('vercel.json', root), 'utf8'));

// a song link is /<videoId>: Vercel rewrites exactly an 11-character id to the song page, and /library to the account page
const rewrites = vercel.rewrites ?? [];
assert.ok(rewrites.some((r) => r.source === '/library' && r.destination === '/library.html'), 'library route');
assert.ok(rewrites.some((r) => r.source === '/:id([A-Za-z0-9_-]{11})' && r.destination === '/index.html'), 'song route');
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
console.log('web ok');
