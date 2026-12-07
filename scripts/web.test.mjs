import { readFile } from 'node:fs/promises';
import assert from 'node:assert';

const root = new URL('../web/', import.meta.url);
const html = await readFile(new URL('index.html', root), 'utf8');
const lib = await readFile(new URL('library.html', root), 'utf8');
const js = await readFile(new URL('library.js', root), 'utf8');
const redirects = await readFile(new URL('_redirects', root), 'utf8');

// a song link is /<videoId>: every address is served the page, which reads the id itself
assert.match(redirects, /^\/\*\s+\/index\.html\s+200/m);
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
