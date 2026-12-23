# Android Google and YouTube sign-in

## Local YouTube Music account and private library (no Data API v3)

Android Settings shows the **Utako account** card: **Sign in to Utako** opens the Account page for optional Supabase sync (Google email sign-in, `com.utako.app://account/callback`). The Account page also has **Sign in to YouTube** for the local YouTube Music web login (`accounts.google.com/v3/signin/identifier`, `prompt=login`) in an ephemeral browser-owned tab, so accounts already signed in on the phone are not listed and the tab shares no cookies with the device browser. Enter email and password on Google's page; that signs in the browser tab only, not Utako.

Windows: Settings → **Account** → **Sign in with Google**, the same Supabase Google sign-in as Android. Utako opens a browser tab for Google; the callback returns to `http://127.0.0.1:43817/callback` on this computer. Allow `http://127.0.0.1:43817/callback` in Supabase Authentication → URL Configuration → Redirect URLs. The session is kept under `private/account.json` (outside backups), and sign-in syncs playlists, listening history and last position with the phone account.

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
4. Open **Account** → **Sign in to Utako**, enter your Google email and tap **Authorize sync**. Only `openid email profile` are requested. YouTube Data API v3 and `youtube.readonly` are not required.

The Supabase session and PKCE attempt remain in `noBackupFilesDir/account.json`. YouTube web cookies are separate. Neither login signs in to the other account.

## Browser lands on c21 instead of Android

Supabase falls back to its Site URL when `redirect_to` is not allowed. Add `com.utako.app://account/callback**` in the same Supabase project used by the APK. Keep c21 configuration, save, then start a fresh login from the APK. Google's authorized redirect stays the Supabase HTTPS callback, not the Android deep link.

Run `./gradlew :shared:test --tests '*YouTubeWebAccountTest' :desktop:test --tests '*DesktopAccountSignInTest' :app:testDebugUnitTest --tests '*AccountBrowserTest' --tests '*GoogleAccountUiTest' --tests '*OutputSettingsTest' --tests '*LauncherIconTest'` with Java 21 and the Android SDK. On Windows use `gradlew.bat`.
