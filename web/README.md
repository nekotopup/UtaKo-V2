# Utako web on Vercel

No build step, bundler, package install, or server function required.

## Vercel project settings

- **Root Directory:** `web`
- **Framework Preset:** Other
- **Build Command:** leave empty
- **Output Directory:** `.`
- **Install Command:** leave empty

`vercel.json` routes `/library` to the account page and valid 11-character YouTube IDs (`/<video_id>`) to the song page. Root `/` is the song-link landing page; account page is `/library`. The site is served with `vercel --prod` or by connecting the repo in Vercel with Root Directory `web`.

## Domain

Add `c21.utako.biz.id` under Vercel → Project → Settings → Domains. Set DNS to the target Vercel gives for that domain. Keep the existing apex domain (`utako.biz.id`) on GitHub Pages.

## Supabase

`config.js` contains the project URL and public publishable key. The publishable key is designed to be visible in browser source; never put `service_role` or other secret keys there. Table access depends on the row-level security policies in `../supabase/migrations/0001_init.sql`.

In Supabase → Authentication → URL Configuration, set Site URL to `https://c21.utako.biz.id` and add `https://c21.utako.biz.id/**` to Redirect URLs if OAuth/email callbacks use this site.

## Check before deploy

From repository root, run:

```sh
node scripts/web.test.mjs
```

Then deploy the `web/` root in Vercel Preview and verify `/library`, a valid `/dQ7xk2LmPa0` route, and static assets load without 404s.
