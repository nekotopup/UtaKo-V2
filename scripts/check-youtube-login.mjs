import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const read = path => readFile(new URL(`../${path}`, import.meta.url), 'utf8');
const android = await read('app/src/main/java/com/utako/app/data/supabase/AccountBrowser.kt');
const profile = await read('app/src/main/java/com/utako/app/ui/settings/ProfileCard.kt');
const windows = await read('desktop/src/main/kotlin/com/utako/desktop/YouTubeLogin.kt');
for (const source of [android, windows]) {
  const url = new URL(source.match(/https:\/\/accounts\.google\.com\/AccountChooser[^"\s]+/)[0]);
  assert.equal(url.searchParams.get('service'), 'youtube');
  const next = new URL(url.searchParams.get('continue'));
  assert.equal(next.origin, 'https://www.youtube.com');
  assert.equal(next.pathname, '/signin');
  assert.ok(next.searchParams.get('next'));
}
const card = profile.split('internal fun ProfileCard()')[1].split('internal fun YouTubeBrowser()')[0];
assert.match(card, /YouTubeBrowser\(\)/);
assert.doesNotMatch(card, /Routes\.ACCOUNT|Sync Utako account|YouTube account and private playlists/);
const launch = windows.split('init {')[1].split('fun cookies()')[0];
assert.match(launch, /--new-window/);
assert.doesNotMatch(launch, /--app=|--remote-debugging|--headless/);
assert.match(windows, /check\(!process\.isAlive\)/);
assert.match(windows, /finally \{ stopBrowser\(\) \}/);
console.log('YouTube login ok: Google account chooser, single Android entry, Windows authentication without debugging');
