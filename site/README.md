# ImhotepOpenBoard Website

One landing page, plain HTML, CSS, and JavaScript with no build step, ready to deploy directly as-is (GitHub Pages, Cloudflare Pages, Vercel, Netlify, or any static host).

- `index.html`, `styles.css`, `main.js` (reveal on scroll), and `theme.js`, a working copy of the app's theme editor that recolors a small window.

## Shared

- `shared/facts.js`: the numbers and links every page shows (version, size, idle CPU and memory, download and repository links). The script fills elements marked `data-fact` and `data-fact-href`.
- `shared/imhotep-openboard-logo.png`: ImhotepOpenBoard logo by Imhotep Tech.
- `shared/clips/`: the motion clips, light and dark, as MP4 with a still. `shared/clips.js` plays them (only on screen, never with reduced motion).
- `shared/shots/`: app screenshots from `tools/snap.sh`, as JPEG at 2000 px wide.
- `shared/icons/`: the ten app icons as light and dark tiles, from `tools/make_icon --tiles`.

## Preview

```bash
python3 -m http.server 4173 --directory site
```

Then open http://localhost:4173/.

## Deploy

The `site/` folder has no build step and uses only relative paths, so you can point any static host directly at `site/`.

Downloads point at `releases/latest/download/ImhotepOpenBoard.dmg` and `releases/latest/download/ImhotepOpenBoard-android-arm64.apk`, which `./release.sh` builds and uploads to every release.
