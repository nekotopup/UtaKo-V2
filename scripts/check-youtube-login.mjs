import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const READ = path => readFile(new URL(`../${path}`, import.meta.url), 'utf8');
const android = await READ('app/src/main/java/com/utako/app/data/supabase/AccountBrowser.kt');
const profile = await READ('app/src/main/java/com/utako/app/ui/settings/ProfileCard.kt');
const windows = await READ('desktop/src/main/kotlin/com/utako/desktop/YouTubeLogin.kt');
for (const source of [android, windows]) {
  const url = new URL(source.match(/https:\/\/accounts\.google\.com\/v3\/signin\/identifier[^"\s]+/)[0]);
  assert.equal(url.searchParams.get('service'), 'youtube');
  assert.equal(url.searchParams.get('prompt'), 'login', 'Google must ask for email and password, not list device accounts');
  assert.equal(url.searchParams.get('flowEntry'), 'ServiceLogin');
  assert.equal(new URL(url.searchParams.get('continue')).origin, 'https://music.youtube.com');
}
assert.match(android, /ENABLE_EPHEMERAL_BROWSING/, 'Android tab shares no cookies with the device browser');
assert.match(android, /putBoolean\("androidx\.browser\.customtabs\.extra\.ENABLE_EPHEMERAL_BROWSING", true\)/);
const card = profile.split('internal fun ProfileCard(')[1].split('internal fun YouTubeBrowser()')[0];
assert.doesNotMatch(card, /YouTubeBrowser\(\)|Sign in to YouTube/);
assert.match(card, /Routes\.ACCOUNT/);
assert.match(card, /Sign in to Utako/);
assert.doesNotMatch(card, /Sync Utako account|YouTube account and private playlists/);
const launch = windows.split('init {')[1].split('fun cookies()')[0];
assert.match(launch, /--new-window/);
assert.doesNotMatch(launch, /--app=|--remote-debugging|--headless/);
assert.match(windows, /check\(!process\.isAlive\)/);
assert.match(windows, /finally \{ stopBrowser\(\) \}/);
console.log('YouTube login ok: Google email/password form, ephemeral Android tab, single Android entry, Windows authentication without debugging');
