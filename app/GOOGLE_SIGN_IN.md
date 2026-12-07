# Android Google sign-in

The Account screen uses Google through Supabase, separate from the read-only YouTube connection.

1. Set `supabaseUrl` and `supabaseKey` in the root `local.properties`, Gradle properties, or environment. Use the project URL and publishable/anon key, never a service-role key. Missing values make sign-in unavailable; playback still works.
2. Enable Google in Supabase Authentication → Providers. Configure its Google web OAuth client and secret on Supabase only. Google's authorized redirect URI is `https://<project-ref>.supabase.co/auth/v1/callback`, not the Android deep link. Enable new-user sign-ups if first-time Google users should create accounts automatically; disable the Email provider for Google-only authentication.
3. Add `com.utako.app://account/callback**` to Supabase Authentication → URL Configuration → Redirect URLs, including the app's random `state` query value. Keep existing web redirect entries. Do not replace the separate YouTube redirect.
4. Open Settings and tap **Login with Youtube** on the profile card. Sign-in uses Google; the YouTube icon is only the requested button design. After browser consent, Android receives `com.utako.app://account/callback?state=...&code=...`, exchanges the code with its persisted PKCE verifier, refreshes Account state, starts sync, and returns to the main app. Provider refusals show a retry message; unsolicited, expired, duplicate, replayed, or implicit-token callbacks are rejected.

Session and pending sign-in stay together in `noBackupFilesDir/account.json`; existing saved sessions still load. No Google secret or new Android OAuth dependency is required.

Checks: `./gradlew :shared:test --tests com.utako.app.data.supabase.SupabaseTest :app:compileDebugKotlin` (Windows: `gradlew.bat`). Requires Java 17+ compatible with the project's Gradle/Android toolchain and an Android SDK.
