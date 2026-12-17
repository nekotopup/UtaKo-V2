# Android Google and YouTube sign-in

## Local YouTube Music account and private library (no Data API v3)

Android Settings now shows only **Sign in to YouTube**. The **Sync Utako account** and **YouTube account and private playlists** shortcuts are temporarily hidden; stored accounts and libraries are not deleted. The remaining button opens Google's email/phone sign-in form (`accounts.google.com/v3/signin/identifier`, `prompt=login`) in an ephemeral browser-owned tab, so the accounts already signed in on the phone are not listed and the tab shares no cookies with the device browser. Enter email and password on Google's page. This signs in the browser tab only, not Utako.

Windows: Settings → **YouTube account** → **Sign in**. A separate, fresh normal Chrome/Edge window opens Google's email/phone sign-in form (`prompt=login`) without remote debugging; existing browser accounts are not read or listed. Finish Google's verification, wait for YouTube Music, **close that separate browser window**, then click **Connect** in Utako. Only then does Utako reopen its temporary profile headlessly with a local debugging connection to read the session. Google can still reject sign-in for account/browser policy reasons; no bypass is used. No Google Cloud project, OAuth client or YouTube Data API v3 is needed. An installed Chrome or Edge browser is required.

This uses YouTube Music's unofficial read-only web endpoints, not Google OAuth. It can break when YouTube changes. Profile, liked songs and private playlists belong to the locally connected web account. Utako does not send likes or playlist edits back to YouTube. Multiple-account switching and automatic cookie renewal are not supported: reconnect when the session expires.

Session cookies grant account access. Android stores them with Android Keystore AES-GCM in `noBackupFilesDir`; WebView data is cleared when the login window closes and excluded from Android backups/device transfer. Windows stores them with user-bound DPAPI under `private/youtube-web.session`; the temporary login profile is closed and cleaned up. Cookies are never written to logs, sent to Supabase, or included in Utako backups. **Disconnect** removes Utako's saved session; it does not delete your Google account.

Supabase account sync remains separate. Android's optional **Authorize sync** asks only for `openid email profile`, not YouTube permissions. You can leave `supabaseUrl` and `supabaseKey` empty to disable that optional feature.

## YouTube in the browser (no Google Cloud Console)

Settings → **Sign in to YouTube** opens Google's email/phone sign-in form for YouTube in a supported Chromium browser. No Google OAuth client, API key, Supabase project or Google Cloud Console setup is needed. This Android browser-only flow never gives Utako your Google password or browser cookies.

The project settings below are only for optional Utako sync, not YouTube web login. For a build without sync, leave both values empty in root `local.properties` and keep your existing `sdk.dir`:

```properties
supabaseUrl=https://lvyecgzluxkiehrwoszr.supabase.co
supabaseKey=sb_publishable_DsUzh0yP-JWiTv7K-gXBug_bS_87qyB
```

This browser-only button stays in Settings. The Account page provides the separate local YouTube Music session described above. Both routes work without Supabase configuration; external browser login alone does not connect private playlists to Utako.

Google owns the sign-in page and browser session. Utako cannot force empty email/password fields or sign you out of Google. On YouTube, choose **Switch account → Add account** to enter another email; use your browser's sign-out controls if you need a fresh session. Signing out can affect other Google sites in that browser.

Copy a public or unlisted playlist link from YouTube and paste it into Utako's **Import a playlist**. Private playlists cannot be imported through browser login, because Utako does not access browser cookies. This route does not expose your YouTube channel profile to Utako or sync your Utako library.

## Optional Utako cloud sync (separate from YouTube)

1. Set `supabaseUrl` and `supabaseKey` using the project URL and publishable/anon key, never a service-role key.
2. Enable Google in Supabase Authentication → Providers. This optional OAuth flow still needs a Google **Web application** client; keep its secret on Supabase, never in the APK. Its Google redirect URI is `https://<project-ref>.supabase.co/auth/v1/callback`.
3. Allow `com.utako.app://account/callback**` in Supabase Authentication → URL Configuration → Redirect URLs. Keep existing c21 web entries.
4. Open Account, under **Sign in to YouTube**, enter your Google email and tap **Authorize sync**. Only `openid email profile` are requested. YouTube Data API v3 and `youtube.readonly` are not required.

The Supabase session and PKCE attempt remain in `noBackupFilesDir/account.json`. YouTube web cookies are separate. Neither login signs in to the other account.

## Browser lands on c21 instead of Android

Supabase falls back to its Site URL when `redirect_to` is not allowed. Add `com.utako.app://account/callback**` in the same Supabase project used by the APK. Keep c21 configuration, save, then start a fresh login from the APK. Google's authorized redirect stays the Supabase HTTPS callback, not the Android deep link.

Run `./gradlew :shared:test --tests '*YouTubeWebAccountTest' :desktop:test --tests '*YouTubeSessionStoreTest' :app:testDebugUnitTest --tests '*AccountBrowserTest' --tests '*GoogleAccountUiTest' --tests '*OutputSettingsTest' --tests '*LauncherIconTest'` with Java 21 and the Android SDK. On Windows use `gradlew.bat`.
