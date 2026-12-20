# Utako web on Vercel

Static pages with no build step or bundler. The only server-side code is the Vercel serverless function `api/ytmusic.js` that powers the recommendation shelf.

## Vercel project settings

- **Root Directory:** `web`
- **Framework Preset:** Other
- **Build Command:** leave empty
- **Output Directory:** `.`
- **Install Command:** leave empty

`vercel.json` rewrites valid 11-character YouTube IDs (`/<video_id>/`) to `/`, the canonical song page. With `cleanUrls`, `/library`, `/music`, `/account` and `/playlist` serve their `.html` files automatically; rewrite destinations must not end in `.html`. Because `trailingSlash` is true, every rewrite source ends with `/` (the incoming URL has been normalized with a trailing slash before rewrites run), and locale roots redirect to `/{lang}/library/`. Localized routes: `/{lang}/library/`, `/{lang}/music/`, `/{lang}/account/`, `/{lang}/playlist/`. The playlist page reads `?name=<title>&s=<comma-separated video ids>` so shared `https://c21.utako.biz.id/playlist/?...` links play in the browser and in the Utako apps. The site is served with `vercel --prod` or by connecting the repo in Vercel with Root Directory `web`. Redeploy after changing routing; APK updates do not update this website.

The song page plays through YouTube's embedded IFrame player, so browser playback needs no server audio proxy. The IFrame stays in the page to serve audio but is visually hidden; the playback bar shows a round cover instead. `Buka Utako` opens the custom APK scheme; Android App Links can open the HTTPS link directly only after the release certificate is published in `/.well-known/assetlinks.json`.

## Domain

Add `c21.utako.biz.id` under Vercel → Project → Settings → Domains. Set DNS to the target Vercel gives for that domain. Keep the existing apex domain (`utako.biz.id`) on GitHub Pages.

## Supabase

`config.js` contains the project URL and public publishable key. Never put `service_role` or other secret keys there.

Run `supabase db push` from the repository root or run the files in [supabase/migrations](../supabase/migrations) in order in the Supabase SQL Editor. If `0001_init.sql` is already installed, continue with `0002_account_listening.sql` (history sync and streak recoveries) and `0003_data_api_access.sql` (Data API grants and playlist ownership). Only song metadata is public. The [local SQL test](../supabase/test.sql) checks two accounts and rolls back its data.

Sign-in uses Google only, through Supabase OAuth with PKCE. New users get an account during Google sign-in; there is no separate registration form. Sessions and the one-time verifier stay in `sessionStorage`.

1. In Google Cloud Console, create an OAuth client of type **Web application**. Set its authorized redirect URI to the callback URL shown in Supabase → Authentication → Sign In / Providers → Google (`https://<project-ref>.supabase.co/auth/v1/callback`).
2. Enable Google in Supabase and enter that client ID and client secret. Keep the secret in Supabase, never `config.js`.
3. In Supabase → Authentication → URL Configuration, set Site URL to `https://c21.utako.biz.id` and add `https://c21.utako.biz.id/**` to Redirect URLs. The wildcard includes `/library?oauth_state=...`, used to match the callback to the browser that started sign-in. Add development/preview origins explicitly if needed. For Android, also allow `com.utako.app://account/callback**` (the app appends a one-time `state` query parameter).
4. Disable the Email provider in Supabase if email/password sign-in must also be rejected by the backend. Removing the form alone does not disable existing password credentials.

## Check before deploy

From repository root, run:

```sh
node scripts/web.test.mjs
```

Then deploy the `web/` root in Vercel Preview and verify `/library`, a valid `/dQ7xk2LmPa0` route, and static assets load without 404s.
## Player layout

`/` opens `/id/library/`. The web player uses utako.biz.id's palette (sand `#f7f1e8`, surface `#eee5d8`, warm ink `#1c1410`, Ember orange `#c2410c`; dark player bar `#15161a` with `#ff8a3d` accent), an editorial hero, library rail, local recently-played cards, and a fixed playback bar with a round spinning cover, centred previous/play/next controls and a progress bar above them. The “For you today” shelf is fetched at runtime from `/api/ytmusic`, which asks YouTube Music's home page for its recommendations; nothing is hard-coded. Search now runs inside the page: the header field asks `/api/ytmusic?q=...` (YouTube Music's song-only search) and renders playable cards in a results section instead of leaving for youtube.com. `/library` is the default home, `/music` holds the full shelf, stats and every song, and `/account` owns Google sign-in and account sync. `/icon.png` is the Utako app icon (favicon and header mark); the `Utako.` wordmark uses Manrope ExtraBold with an Ember orange dot, and all UI glyphs come from the shared stroke set in `/icons.js`.

Run the existing static server or Vercel preview and open `/check.html` for the runnable UI check. Browser-local listening history is separate from Supabase's synced listening. Google account sync is unchanged; the Android/Windows local YouTube session is not transferred to this website.

`/api/ytmusic` is a Vercel serverless function (`web/api/ytmusic.js`). `/v1/update/download?pkg=com.utako.app&os=android` rewrites to `/api/download` (`web/api/download.js`), which redirects (302) to the newest Android APK asset in the `nekotopup/utako-downloads` GitHub releases; `os` also accepts `windows`, `macos`, `linux` and `ios`. Add the download host (`d15.utako.biz.id` or `c21.utako.biz.id`) under Vercel → Project → Settings → Domains, with DNS pointing at Vercel. It fetches `https://music.youtube.com/` to read the current `INNERTUBE_CLIENT_VERSION`, then calls YouTube Music's `browse` endpoint for `FEmusic_home` (or `search` with the songs-only filter when `q` is given) and returns the first songs as `{ id, title, artist, thumb }`. Responses are cached for 30 minutes. It sends no cookies and no account data, and needs no API key. On a plain static server without `/api`, the shelf shows a retry message instead. A shared song page reads the real video title and artist from YouTube's oEmbed endpoint, with the Supabase row as an optional extra.

## Languages

Home: `/id/library/`, `/en/library/`, `/ja/library/`. Song links: `/{lang}/{video_id}/`; the old `/{video_id}/` route still works. The header language picker keeps the current song, query string and fragment while changing languages. UI text, player controls and local error messages are translated; user-created playlist names and song metadata are not changed. Google OAuth callbacks retain their locale path, covered by the existing Supabase `https://c21.utako.biz.id/**` redirect allowlist.
