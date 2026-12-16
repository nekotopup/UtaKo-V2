# Android Google and YouTube sign-in

## Local YouTube Music account and private library (no Data API v3)

Android: Settings → **YouTube account and private playlists** → **Sign in to YouTube Music**. Read the session disclosure, finish login on Google's own page, then tap **Connect this account**. **Load my YouTube library** lists liked songs and saved playlists; **Import** creates a local Utako playlist. The account name is shown in Settings. Google may refuse Android WebView login: no user-agent spoofing or SSL bypass is used, and this flow cannot promise to work for every account/device.

Windows: Settings → **YouTube account** → **Sign in**. A separate, fresh Chrome/Edge app window opens; existing browser accounts are not read. Finish Google's verification, then click **Connect** in Utako. No Google Cloud project, OAuth client or YouTube Data API v3 is needed. An installed Chrome or Edge browser is required.

This uses YouTube Music's unofficial read-only web endpoints, not Google OAuth. It can break when YouTube changes. Profile, liked songs and private playlists belong to the locally connected web account. Utako does not send likes or playlist edits back to YouTube. Multiple-account switching and automatic cookie renewal are not supported: reconnect when the session expires.

Session cookies grant account access. Android stores them with Android Keystore AES-GCM in `noBackupFilesDir`; WebView data is cleared when the login window closes and excluded from Android backups/device transfer. Windows stores them with user-bound DPAPI under `private/youtube-web.session`; the temporary login profile is closed and cleaned up. Cookies are never written to logs, sent to Supabase, or included in Utako backups. **Disconnect** removes Utako's saved session; it does not delete your Google account.

Supabase account sync remains separate. Android's optional **Authorize sync** asks only for `openid email profile`, not YouTube permissions. You can leave `supabaseUrl` and `supabaseKey` empty to disable that optional feature.

## YouTube in the browser (no Google Cloud Console)

Settings → **Sign in to YouTube** opens YouTube's own sign-in page in a supported Chromium browser. No Google OAuth client, API key, Supabase project or Google Cloud Console setup is needed. Utako never receives your Google password or browser cookies.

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
4. Open **Sync Utako account**, enter your Google email and tap **Authorize sync**. Only `openid email profile` are requested. YouTube Data API v3 and `youtube.readonly` are not required.

The Supabase session and PKCE attempt remain in `noBackupFilesDir/account.json`. YouTube web cookies are separate. Neither login signs in to the other account.

## Browser lands on c21 instead of Android

Supabase falls back to its Site URL when `redirect_to` is not allowed. Add `com.utako.app://account/callback**` in the same Supabase project used by the APK. Keep c21 configuration, save, then start a fresh login from the APK. Google's authorized redirect stays the Supabase HTTPS callback, not the Android deep link.

Run `./gradlew :shared:test --tests '*YouTubeWebAccountTest' :desktop:test --tests '*YouTubeSessionStoreTest' :app:testDebugUnitTest --tests '*AccountBrowserTest' --tests '*GoogleAccountUiTest' --tests '*OutputSettingsTest' --tests '*LauncherIconTest'` with Java 21 and the Android SDK. On Windows use `gradlew.bat`.
