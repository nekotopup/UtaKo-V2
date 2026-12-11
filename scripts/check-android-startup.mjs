import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const root = new URL('../', import.meta.url);
const read = path => readFileSync(new URL(path, root), 'utf8');
const activity = read('app/src/main/java/com/utako/app/MainActivity.kt');
assert.doesNotMatch(activity, /SplashStart|SplashHost|shouldPlaySplash|setOnExitAnimationListener|splashPlayed/);
assert.match(activity, /AppShell\(container, shared\.value, \{ shared\.value = null \}, songLink\.value/);
assert.match(activity, /if \(!covered\) Scaffold/);
assert.match(read('app/src/main/res/values/themes.xml'), /name="android:windowBackground">#FF0C0D10</);
assert.match(read('app/src/main/res/values-v31/themes.xml'), /name="android:windowSplashScreenAnimatedIcon">@drawable\/splash_empty</);
assert.match(read('app/src/main/res/drawable/splash_empty.xml'), /android:color="@android:color\/transparent"/);
const variants = ['forest', 'midnight', 'mono', 'ocean', 'round', 'sakura', 'sunset'];
const res = 'app/src/main/res/';
for (const name of variants) {
    for (const dir of ['drawable', 'mipmap-anydpi-v26']) {
        const xml = read(`${res}${dir}/ic_launcher_${name}.xml`);
        assert.match(xml, /android:pivotX="54" android:pivotY="54" android:scaleX="0.85" android:scaleY="0.85"/);
        assert.equal((xml.match(/<group\b/g) || []).length, (xml.match(/<\/group>/g) || []).length, `${dir}/${name}`);
    }
}
assert.match(read(`${res}drawable/ic_launcher_foreground.xml`), /android:width="34dp" android:height="42.5dp" android:gravity="center"/);
for (const path of ['drawable/ic_launcher_glass.xml', 'drawable/ic_launcher_glass_monochrome.xml', 'mipmap-anydpi-v26/ic_launcher_glass.xml']) {
    assert.match(read(res + path), /android:scaleX="0.6" android:scaleY="0.6"/);
}
assert.match(read(`${res}drawable/ic_launcher_alternate_monochrome.xml`), /android:scaleX="0.85" android:scaleY="0.85"/);
assert.match(read('app/src/main/java/com/utako/app/ui/settings/LauncherIcon.kt'), /DEFAULT\("Default", R\.drawable\.ic_launcher_preview/);
console.log('Android startup and launcher checks passed: no custom splash, padded icons and matching preview.');
