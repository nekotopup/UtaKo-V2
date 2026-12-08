# Android Google and YouTube sign-in

One Google sign-in through Supabase provides the Utako account and read-only access to YouTube playlists. There is no separate YouTube OAuth client, connect button, or Android YouTube redirect.

1. Set `supabaseUrl` and `supabaseKey` in root `local.properties`, Gradle properties, or environment. Use the project URL and publishable/anon key, never a service-role key.
2. Enable Google in Supabase Authentication → Providers. Configure the Google **Web application** client and secret on Supabase only. In Google Cloud, its authorized redirect URI must match the Supabase callback: `https://<project-ref>.supabase.co/auth/v1/callback`.
3. Enable **YouTube Data API v3** in that Google Cloud project. Configure `https://www.googleapis.com/auth/youtube.readonly` in the consent screen's Data Access alongside `openid`, `email`, and `profile`. While the OAuth app is in Testing, add permitted Google accounts as test users. Public access to sensitive scopes may require Google's verification.
4. In Supabase Authentication → URL Configuration → Redirect URLs, allow `com.utako.app://account/callback**` to include the app's one-time state query. Keep existing c21 Site URL and web entries.
5. Open Settings → **Login with Youtube**. The app requests Google identity plus read-only YouTube permission in the same consent flow. Supabase redirects to Android, exchanges the PKCE code, and returns the Google `provider_token` alongside the separate Supabase session.
6. Open Manage account → **Load my YouTube playlists**. YouTube API calls use only Google's provider token, never the Supabase access token. Sign-out removes access through this account.

Existing users must sign in again once to grant the new YouTube scope. Users may decline that permission; account sign-in does not prove YouTube access was granted. API permission errors are shown explicitly.

Google provider tokens expire independently of Supabase sessions. Supabase session refresh does not renew Google access. This version asks for Google sign-in again when YouTube returns 401; it does not ship a Google client secret or silently claim an expired token works. Server-side Google refresh-token handling can be added if uninterrupted long-term API access is needed.

Session and pending sign-in stay in `noBackupFilesDir/account.json`. The old separate `youtube.json` is no longer read or used.

## Browser lands on c21 instead of Android

Supabase falls back to its Site URL when `redirect_to` is not allowed. Add `com.utako.app://account/callback**` in the same Supabase project used by the APK. Keep c21 configuration, save, then start a fresh login from the APK. Google's authorized redirect stays the Supabase HTTPS callback, not the Android deep link.

Checks: `./gradlew :shared:test --tests com.utako.app.data.youtube.YouTubeAccountTest --tests com.utako.app.data.supabase.SupabaseTest :app:testDebugUnitTest --tests com.utako.app.data.YouTubeRedirectTest` (Windows: `gradlew.bat`). Requires Java 17+ compatible with the project toolchain and an Android SDK.
