# Android Google and YouTube sign-in

One Google sign-in through Supabase provides the Utako account and read-only access to the YouTube channel and playlists.

1. Set `supabaseUrl` and `supabaseKey` in root `local.properties`, Gradle properties, or environment. Use the project URL and publishable/anon key, never a service-role key.
2. Enable Google in Supabase Authentication → Providers. Configure the Google **Web application** client and secret on Supabase only. In Google Cloud, its authorized redirect URI must match the Supabase callback: `https://<project-ref>.supabase.co/auth/v1/callback`.
3. Enable **YouTube Data API v3** in that Google Cloud project. Configure `https://www.googleapis.com/auth/youtube.readonly` in the consent screen's Data Access alongside `openid`, `email`, and `profile`. While the OAuth app is in Testing, add permitted Google accounts as test users. Public access to sensitive scopes may require Google's verification.
4. In Supabase Authentication → URL Configuration → Redirect URLs, allow `com.utako.app://account/callback**` to include the app's one-time state query. Keep existing c21 Site URL and web entries.
5. In Settings → **Connect YouTube**, enter the primary Google Account email and tap **Continue with Google**. Complete verification and consent in the Chromium Custom Tab. The email is sent as `login_hint`. After the PKCE exchange, Utako checks the returned email before saving the session. Choosing a different account preserves any existing session.
6. Settings and **Manage account** show the channel name, handle and photo returned by `channels.list` with `mine=true`. YouTube API calls use Google's `provider_token`. Open **Load my YouTube playlists** to import playlists.

Existing users must sign in again once to grant the new YouTube scope. Users may decline that permission; account sign-in does not prove YouTube access was granted. API permission errors are shown explicitly.

Google provider tokens expire independently of Supabase sessions. Use **Manage account → Reconnect YouTube** to renew Google access when YouTube returns 401.

Session and pending sign-in stay in `noBackupFilesDir/account.json`. The old separate `youtube.json` is no longer read or used.

## Browser lands on c21 instead of Android

Supabase falls back to its Site URL when `redirect_to` is not allowed. Add `com.utako.app://account/callback**` in the same Supabase project used by the APK. Keep c21 configuration, save, then start a fresh login from the APK. Google's authorized redirect stays the Supabase HTTPS callback, not the Android deep link.

Run `./gradlew :shared:test --tests '*YouTubeAccountTest' --tests '*SupabaseTest' :app:testDebugUnitTest --tests '*YouTubeRedirectTest' --tests '*AccountBrowserTest' --tests '*GoogleAccountUiTest'` with Java 21 and the Android SDK. On Windows use `gradlew.bat`.
